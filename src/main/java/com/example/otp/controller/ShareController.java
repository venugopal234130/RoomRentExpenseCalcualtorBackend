package com.example.otp.controller;

import com.example.otp.repository.ExpenseRepository.ExpenseSummaryRow;
import com.example.otp.entity.SharedReceipt;
import com.example.otp.entity.Expense;
import com.example.otp.security.AuthenticatedUser;
import com.example.otp.repository.ExpenseRepository;
import com.example.otp.repository.OtpChallengeRepository;
import com.example.otp.repository.SharedReceiptRepository;
import com.example.otp.service.ExpensePdfService;
import com.example.otp.service.SmsSender;
import com.example.otp.service.GroupMembershipService;
import com.example.otp.websocket.NotificationWebSocketEndpoint;
import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/share")
public class ShareController {
    private static final Logger log = LoggerFactory.getLogger(ShareController.class);

    private final OtpChallengeRepository otpRepository;
    private final ExpenseRepository expenseRepository;
    private final SharedReceiptRepository receiptRepository;
    private final ExpensePdfService pdfService;
    private final SmsSender smsSender;
    private final GroupMembershipService groupMembershipService;
    private final String twilioSid;
    private final String twilioToken;
    private final String twilioFrom;
    private volatile boolean twilioInitialized = false;

    public ShareController(
            OtpChallengeRepository otpRepository,
            ExpenseRepository expenseRepository,
            SharedReceiptRepository receiptRepository,
            ExpensePdfService pdfService,
            SmsSender smsSender,
            GroupMembershipService groupMembershipService,
            @Value("${app.sms.twilio.account-sid:}") String twilioSid,
            @Value("${app.sms.twilio.auth-token:}") String twilioToken,
            @Value("${app.sms.twilio.from-number:}") String twilioFrom) {
        this.otpRepository = otpRepository;
        this.expenseRepository = expenseRepository;
        this.receiptRepository = receiptRepository;
        this.pdfService = pdfService;
        this.smsSender = smsSender;
        this.groupMembershipService = groupMembershipService;
        this.twilioSid = twilioSid == null ? "" : twilioSid.trim();
        this.twilioToken = twilioToken == null ? "" : twilioToken.trim();
        this.twilioFrom = twilioFrom == null ? "" : twilioFrom.trim();
    }

    public record LoggedInUser(String phoneNumber, Instant lastLoginAt, boolean online) {}

    public record ShareRequest(
            @NotEmpty List<String> recipientPhones,
            @Size(max = 200) String note
    ) {}

    public record GeneratedReceipt(
            UUID id,
            String recipientPhone,
            String fileName,
            String downloadUrl,
            boolean smsSent,
            int pushDevicesDelivered,
            Instant createdAt
    ) {}

    public record SharePdfResult(
            int generatedCount,
            int smsSentCount,
            int pushDeliveredCount,
            BigDecimal totalAmount,
            BigDecimal splitShareAmount,
            int expenseCount,
            List<GeneratedReceipt> receipts,
            String smsNotice
    ) {}

    public record PushNotifyRequest(
            @NotEmpty List<String> recipientPhones,
            UUID receiptId,
            @Size(max = 120) String title,
            @Size(max = 400) String message
    ) {}

    public record PushNotifyResult(
            int targetUsers,
            int deliveredUsers,
            int deliveredDevices,
            List<String> offlineUsers
    ) {}

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public List<LoggedInUser> listLoggedInUsers(Authentication auth) {
        groupMembershipService.requireAdmin(Expense.LEGACY_GROUP_ID, AuthenticatedUser.from(auth).id());
        return otpRepository.findLoggedInUsers().stream()
                .map(row -> {
                    String phone = (String) row[0];
                    return new LoggedInUser(phone, (Instant) row[1], NotificationWebSocketEndpoint.isConnected(phone));
                })
                .toList();
    }

    @PostMapping("/send-pdf")
    @Transactional
    public SharePdfResult generateAndSendPdfs(@Valid @RequestBody ShareRequest request, Authentication auth) {
        groupMembershipService.requireAdmin(Expense.LEGACY_GROUP_ID, AuthenticatedUser.from(auth).id());
        Set<String> recipients = new LinkedHashSet<>();
        for (String phone : request.recipientPhones()) {
            if (phone != null && !phone.isBlank()) {
                recipients.add(phone.trim());
            }
        }
        if (recipients.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select at least one user to share with.");
        }

        List<ExpenseSummaryRow> expenses = expenseRepository.findSummaryRowsByGroupId(Expense.LEGACY_GROUP_ID);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal splitShare = BigDecimal.ZERO;
        for (ExpenseSummaryRow e : expenses) {
            total = total.add(e.amount());
            int count = Math.max(1, e.splitAmong());
            splitShare = splitShare.add(e.amount().divide(BigDecimal.valueOf(count), 6, RoundingMode.HALF_UP));
        }
        total = total.setScale(2, RoundingMode.HALF_UP);
        splitShare = splitShare.setScale(2, RoundingMode.HALF_UP);

        String senderPhone = auth.getName();
        String note = request.note() == null ? "" : request.note().trim();
        Instant now = Instant.now();
        String dateStamp = LocalDate.now().toString();
        NumberFormat inr = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN"));

        List<GeneratedReceipt> generated = new ArrayList<>();
        int smsSentCount = 0;
        int pushDeliveredCount = 0;
        String smsNotice = null;

        for (String recipient : recipients) {
            byte[] pdfBytes = pdfService.generateIndividualSharePdf(
                    recipient, senderPhone, expenses, total, splitShare, note, now
            );
            String safePhone = recipient.replaceAll("[^0-9]", "");
            String fileName = "expense-share-" + safePhone + "-" + dateStamp + ".pdf";
            SharedReceipt saved = receiptRepository.save(new SharedReceipt(
                    Expense.LEGACY_GROUP_ID, senderPhone, recipient, total, splitShare, expenses.size(), note, fileName, pdfBytes
            ));
            String downloadUrl = "/api/share/receipts/" + saved.getId() + "/pdf";

            String pushMessage = "Your individual share is " + inr.format(splitShare)
                    + " (Total: " + inr.format(total) + ", " + expenses.size()
                    + (expenses.size() == 1 ? " expense)." : " expenses).")
                    + (note.isEmpty() ? "" : " Note: " + note);

            int devices = pushReceiptNotification(recipient, senderPhone, saved, pushMessage);
            if (devices > 0) {
                pushDeliveredCount++;
            }

            String smsMessage = "FlatWallet PDF from " + senderPhone + ": " + pushMessage;
            boolean smsSent = trySendSms(recipient, smsMessage);
            if (smsSent) {
                smsSentCount++;
            } else if (smsNotice == null && devices == 0) {
                smsNotice = "PDFs generated and saved. Recipients who are offline will see the download link when you share via WhatsApp/SMS/Download below.";
            }

            generated.add(new GeneratedReceipt(
                    saved.getId(), recipient, fileName, downloadUrl, smsSent, devices, saved.getCreatedAt()
            ));
        }

        return new SharePdfResult(
                generated.size(),
                smsSentCount,
                pushDeliveredCount,
                total,
                splitShare,
                expenses.size(),
                generated,
                smsNotice
        );
    }

    @PostMapping("/notify")
    @Transactional(readOnly = true)
    public PushNotifyResult pushNotify(@Valid @RequestBody PushNotifyRequest request, Authentication auth) {
        groupMembershipService.requireAdmin(Expense.LEGACY_GROUP_ID, AuthenticatedUser.from(auth).id());
        String senderPhone = auth.getName();
        SharedReceipt receipt = request.receiptId() == null ? null
                : receiptRepository.findById(request.receiptId())
                        .filter(candidate -> Expense.LEGACY_GROUP_ID.equals(candidate.getGroupId()))
                        .orElse(null);

        NumberFormat inr = NumberFormat.getCurrencyInstance(Locale.forLanguageTag("en-IN"));
        String title = (request.title() == null || request.title().isBlank())
                ? "Expense Share Notification" : request.title().trim();
        String message = (request.message() == null || request.message().isBlank())
                ? (receipt != null
                        ? "Your individual share is " + inr.format(receipt.getSplitShareAmount())
                                + " (Total: " + inr.format(receipt.getTotalAmount()) + " across "
                                + receipt.getExpenseCount() + (receipt.getExpenseCount() == 1 ? " expense)." : " expenses).")
                        : "Admin shared an updated expense statement with you.")
                : request.message().trim();

        Set<String> targets = new LinkedHashSet<>();
        for (String phone : request.recipientPhones()) {
            if (phone != null && !phone.isBlank()) {
                targets.add(phone.trim());
            }
        }

        int deliveredUsers = 0;
        int deliveredDevices = 0;
        List<String> offline = new ArrayList<>();

        for (String target : targets) {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("type", receipt != null ? "PDF_RECEIPT" : "ALERT");
            payload.put("title", title);
            payload.put("message", message);
            payload.put("senderPhone", senderPhone);
            payload.put("timestamp", Instant.now().toString());
            if (receipt != null) {
                payload.put("receiptId", receipt.getId().toString());
                payload.put("fileName", receipt.getFileName());
                payload.put("downloadUrl", "/api/share/receipts/" + receipt.getId() + "/pdf");
                payload.put("splitShareAmount", receipt.getSplitShareAmount());
                payload.put("totalAmount", receipt.getTotalAmount());
                payload.put("expenseCount", receipt.getExpenseCount());
            }
            int devices = NotificationWebSocketEndpoint.sendToPhone(target, payload);
            if (devices > 0) {
                deliveredUsers++;
                deliveredDevices += devices;
            } else {
                offline.add(target);
            }
        }

        return new PushNotifyResult(targets.size(), deliveredUsers, deliveredDevices, offline);
    }

    private int pushReceiptNotification(String recipient, String senderPhone, SharedReceipt saved, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("type", "PDF_RECEIPT");
        payload.put("title", "New Expense PDF Receipt");
        payload.put("message", message);
        payload.put("senderPhone", senderPhone);
        payload.put("receiptId", saved.getId().toString());
        payload.put("fileName", saved.getFileName());
        payload.put("downloadUrl", "/api/share/receipts/" + saved.getId() + "/pdf");
        payload.put("splitShareAmount", saved.getSplitShareAmount());
        payload.put("totalAmount", saved.getTotalAmount());
        payload.put("expenseCount", saved.getExpenseCount());
        payload.put("timestamp", Instant.now().toString());
        return NotificationWebSocketEndpoint.sendToPhone(recipient, payload);
    }

    @GetMapping("/receipts/{id}/pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> downloadReceiptPdf(@PathVariable UUID id) {
        SharedReceipt receipt = receiptRepository.findById(id)
                .filter(candidate -> Expense.LEGACY_GROUP_ID.equals(candidate.getGroupId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt PDF not found"));
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + receipt.getFileName().replace("\"", "") + "\"")
                .body(receipt.getPdfData());
    }

    private boolean trySendSms(String recipient, String message) {
        try {
            smsSender.send(recipient, message);
            log.info("Direct SMS sent for PDF receipt to {}", recipient);
            return true;
        } catch (UnsupportedOperationException ex) {
            if (!hasTwilioConfig()) {
                return false;
            }
            try {
                if (!twilioInitialized) {
                    synchronized (this) {
                        if (!twilioInitialized) {
                            Twilio.init(twilioSid, twilioToken);
                            twilioInitialized = true;
                        }
                    }
                }
                Message.creator(new PhoneNumber(recipient), new PhoneNumber(twilioFrom), message).create();
                log.info("Direct Twilio SMS sent for PDF receipt to {}", recipient);
                return true;
            } catch (Exception twilioEx) {
                log.warn("Twilio SMS failed for {}: {}", recipient, twilioEx.getMessage());
                return false;
            }
        } catch (Exception ex) {
            log.warn("Direct SMS failed for {}: {}", recipient, ex.getMessage());
            return false;
        }
    }

    private boolean hasTwilioConfig() {
        return !twilioSid.isEmpty() && !twilioToken.isEmpty() && !twilioFrom.isEmpty();
    }
}

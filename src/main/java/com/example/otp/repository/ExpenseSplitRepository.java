package com.example.otp.repository;

import com.example.otp.entity.ExpenseSplit;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseSplitRepository extends JpaRepository<ExpenseSplit, UUID> {
    List<ExpenseSplit> findAllByExpenseIdOrderByUserIdAsc(UUID expenseId);

    List<ExpenseSplit> findAllByGroupId(UUID groupId);

    void deleteAllByExpenseId(UUID expenseId);
}

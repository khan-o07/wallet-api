package com.sohaib.walletapi.account;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    @Modifying
    @Query("""
            update Account a
               set a.balancePaise = a.balancePaise - :amount, a.version = a.version + 1
             where a.id = :id and a.balancePaise >= :amount
            """)
    int debitIfSufficient(@Param("id") long id, @Param("amount") long amount);
}

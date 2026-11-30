package com.restApi.bankApp.entities;

import com.restApi.bankApp.enums.TransactionStatus;
import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity @Data @Table(name="transactions", indexes={@Index(name="idx_tx_from_time",columnList="from_account_id,timestamp"),@Index(name="idx_tx_to_time",columnList="to_account_id,timestamp")})
public class Transaction {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne @JoinColumn(name="from_account_id") private Account fromAccount;
    @ManyToOne @JoinColumn(name="to_account_id") private Account toAccount;
    @Column(nullable=false, precision=19, scale=2) private BigDecimal amount;
    @Column(nullable=false) private LocalDateTime timestamp;
    @Column(length=255) private String description;
    @Enumerated(EnumType.STRING) private TransactionStatus status;
    public Transaction() { timestamp=LocalDateTime.now(java.time.Clock.systemUTC()); status=TransactionStatus.COMPLETED; }
}

package com.restApi.bankApp.entities;

import jakarta.persistence.*;
import lombok.Data;
import java.math.BigDecimal;

@Entity @Data @Table(name="account")
public class Account {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private int id;
    @Column(name="accountHolderName") private String accountHolderName;
    @Column(precision=19, scale=2) private BigDecimal balance = new BigDecimal("5000.00");
}

package com.restApi.bankApp.entities;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter @Setter
@Table(name="auth")
public class Auth {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name="id")
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private int id;

    @Column(name="username", unique = true, nullable = false)
    private String username;

    @Column(name="password", nullable = false)
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    @Column(name="email", unique = true)
    private String email;

    @Column(name="role")
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private String role;

    @OneToOne
    @JoinColumn(name = "account_id")
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private Account account;
}

package com.businessos.user;

import com.businessos.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Global application user mapped to an external Amazon Cognito subject.
 */
@Entity
@Table(
        name = "app_user",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_app_user_cognito_sub", columnNames = "cognito_sub")
        },
        indexes = {
            @Index(name = "idx_app_user_email", columnList = "email")
        })
public class AppUser extends BaseEntity {

    @Column(name = "cognito_sub", nullable = false, updatable = false, length = 255)
    private String cognitoSub;

    @Column(name = "email", nullable = false, length = 320)
    private String email;

    @Column(name = "name", length = 255)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private AppUserStatus status;

    protected AppUser() {}

    public AppUser(String cognitoSub, String email, String name, AppUserStatus status) {
        this.cognitoSub = cognitoSub;
        this.email = email;
        this.name = name;
        this.status = status;
    }

    public String getCognitoSub() {
        return cognitoSub;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public AppUserStatus getStatus() {
        return status;
    }

    public void setStatus(AppUserStatus status) {
        this.status = status;
    }
}

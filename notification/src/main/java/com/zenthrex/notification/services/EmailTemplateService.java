package com.zenthrex.notification.services;

import com.zenthrex.core.entites.user.Account;

public interface EmailTemplateService {

    String buildWelcomeEmailText(Account account, String temporaryPassword);

    String buildPasswordChangeText(Account account);

    String buildStatusChangeText(Account account, String newStatus, String reason);

    String buildVerificationResultText(Account account, boolean approved, String notes);

    String buildProUpgradeResultText(Account account, boolean approved, String notes);

    String buildSecurityAlertText(Account account, String alertType);
}

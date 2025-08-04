package com.zenthrex.notification.services;

import com.zenthrex.core.entites.accessory.Accessory;
import com.zenthrex.core.entites.caravan.Caravan;
import com.zenthrex.core.entites.caravan.CaravanBooking;
import com.zenthrex.core.entites.crm.Order;
import com.zenthrex.core.entites.user.Account;

/**
 * Unified Notification Service Interface
 * Consolidates all notification functionality
 */
public interface NotificationService {

    // ==================== EMAIL NOTIFICATIONS ====================

    /**
     * User-related notifications
     */
    void sendWelcomeEmail(Account account, String temporaryPassword);

    void sendPasswordChangeConfirmation(Account account);

    void sendStatusChangeNotification(Account account, String newStatus, String reason);

    void sendProfileVerificationResult(Account account, boolean approved, String notes);

    void sendProUpgradeResult(Account account, boolean approved, String notes);

    /**
     * Order-related notifications
     */
    void sendOrderConfirmation(Order order);

    void sendOrderStatusUpdate(Order order, String oldStatus);

    void sendOrderCompletion(Order order);

    void sendOrderCancellation(Order order, String reason);

    /**
     * Caravan-related notifications
     */
    void sendCaravanBookingConfirmation(CaravanBooking booking);

    void sendCaravanApprovalNotification(Caravan caravan);

    void sendCaravanRejectionNotification(Caravan caravan, String reason);

    /**
     * Accessory-related notifications
     */
    void sendAccessorySubmissionNotification(Accessory accessory);

    void sendAccessoryApprovalNotification(Accessory accessory, String notes);

    void sendAccessoryRejectionNotification(Accessory accessory, String reason);

    // ==================== IN-APP NOTIFICATIONS ====================

    /**
     * Create in-app notification
     */
    void createInAppNotification(Account account, String title, String message, String type);

    void createInAppNotification(Account account, String title, String message, String type, String actionUrl);

    /**
     * System notifications
     */
    void sendSystemMaintenanceNotification();

    void sendSecurityAlertNotification(Account account, String alertType);

    // ==================== SMS NOTIFICATIONS ====================

    /**
     * SMS notifications for critical events
     */
    void sendBookingReminderSMS(Account account, CaravanBooking booking);

    void sendSecurityCodeSMS(Account account, String code);

    void sendPaymentConfirmationSMS(Account account, Order order);

    // ==================== PUSH NOTIFICATIONS ====================

    /**
     * Push notifications for mobile apps
     */
    void sendPushNotification(Account account, String title, String message);

    void sendBulkPushNotification(String userRole, String title, String message);

    // ==================== BULK NOTIFICATIONS ====================

    /**
     * Marketing and bulk communications
     */
    void sendMarketingEmail(String templateName, Object data);

    void sendNewsletterToSubscribers(String subject, String content);

    void sendBulkNotificationByRole(String role, String subject, String message);
}

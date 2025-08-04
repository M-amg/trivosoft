package com.zenthrex.notification.services;

import com.zenthrex.core.entites.accessory.Accessory;
import com.zenthrex.core.entites.caravan.Caravan;
import com.zenthrex.core.entites.caravan.CaravanBooking;
import com.zenthrex.core.entites.crm.Order;
import com.zenthrex.core.entites.user.Account;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private final EmailService emailService;
    private final InAppNotificationService inAppNotificationService;
    private final SMSService smsService;
    private final PushNotificationService pushNotificationService;

    // ==================== EMAIL NOTIFICATIONS ====================

    @Override
    public void sendWelcomeEmail(Account account, String temporaryPassword) {
        log.info("Sending welcome email to: {}", account.getEmail());
        emailService.sendWelcomeEmail(account, temporaryPassword);
    }

    @Override
    public void sendPasswordChangeConfirmation(Account account) {
        log.info("Sending password change confirmation to: {}", account.getEmail());
        emailService.sendPasswordChangeConfirmation(account);
    }

    @Override
    public void sendStatusChangeNotification(Account account, String newStatus, String reason) {
        log.info("Sending status change notification to: {}", account.getEmail());
        emailService.sendStatusChangeNotification(account, newStatus, reason);
        inAppNotificationService.createNotification(account, "Statut du compte modifié",
                "Votre statut de compte a été modifié: " + newStatus, "ACCOUNT");
    }

    @Override
    public void sendProfileVerificationResult(Account account, boolean approved, String notes) {
        log.info("Sending verification result to: {} - approved: {}", account.getEmail(), approved);
        emailService.sendProfileVerificationResult(account, approved, notes);

        String message = approved ?
                "Votre profil a été vérifié avec succès" :
                "Votre demande de vérification a été rejetée";
        inAppNotificationService.createNotification(account, "Résultat de vérification", message, "VERIFICATION");
    }

    @Override
    public void sendProUpgradeResult(Account account, boolean approved, String notes) {
        log.info("Sending pro upgrade result to: {} - approved: {}", account.getEmail(), approved);
        emailService.sendProUpgradeResult(account, approved, notes);

        String message = approved ?
                "Votre demande de passage Pro a été approuvée" :
                "Votre demande de passage Pro a été rejetée";
        inAppNotificationService.createNotification(account, "Demande Pro", message, "UPGRADE");
    }

    // ==================== ORDER NOTIFICATIONS ====================

    @Override
    public void sendOrderConfirmation(Order order) {
        log.info("Sending order confirmation for: {}", order.getOrderNumber());
        emailService.sendOrderConfirmation(order);

        // Create in-app notification
        Account customer = getOrderCustomer(order); // Helper method to get customer
        if (customer != null) {
            inAppNotificationService.createNotification(customer,
                    "Commande confirmée",
                    "Votre commande " + order.getOrderNumber() + " a été confirmée",
                    "ORDER");
        }
    }

    @Override
    public void sendOrderStatusUpdate(Order order, String oldStatus) {
        log.info("Sending order status update for: {}", order.getOrderNumber());
        emailService.sendOrderStatusUpdate(order, oldStatus);
    }

    @Override
    public void sendOrderCompletion(Order order) {
        log.info("Sending order completion for: {}", order.getOrderNumber());
        emailService.sendOrderCompletion(order);
    }

    @Override
    public void sendOrderCancellation(Order order, String reason) {
        log.info("Sending order cancellation for: {}", order.getOrderNumber());
        emailService.sendOrderCancellation(order, reason);
    }

    // ==================== CARAVAN NOTIFICATIONS ====================

    @Override
    public void sendCaravanBookingConfirmation(CaravanBooking booking) {
        log.info("Sending caravan booking confirmation for: {}", booking.getId());
        emailService.sendCaravanBookingConfirmation(booking);

        // Send SMS reminder
        Account customer = getBookingCustomer(booking); // Helper method
        if (customer != null && customer.getPhone() != null) {
            smsService.sendBookingConfirmation(customer.getPhone(), booking);
        }
    }

    @Override
    public void sendCaravanApprovalNotification(Caravan caravan) {
        log.info("Sending caravan approval for: {}", caravan.getId());
        emailService.sendCaravanApprovalNotification(caravan);

        if (caravan.getAccount() != null) {
            inAppNotificationService.createNotification(caravan.getAccount(),
                    "Caravane approuvée",
                    "Votre caravane '" + caravan.getTitle() + "' a été approuvée",
                    "APPROVAL");
        }
    }

    @Override
    public void sendCaravanRejectionNotification(Caravan caravan, String reason) {
        log.info("Sending caravan rejection for: {}", caravan.getId());
        emailService.sendCaravanRejectionNotification(caravan, reason);
    }

    // ==================== ACCESSORY NOTIFICATIONS ====================

    @Override
    public void sendAccessorySubmissionNotification(Accessory accessory) {
        log.info("Sending accessory submission notification for: {}", accessory.getId());
        emailService.sendAccessorySubmissionNotification(accessory);
    }

    @Override
    public void sendAccessoryApprovalNotification(Accessory accessory, String notes) {
        log.info("Sending accessory approval for: {}", accessory.getId());
        emailService.sendAccessoryApprovalNotification(accessory, notes);
    }

    @Override
    public void sendAccessoryRejectionNotification(Accessory accessory, String reason) {
        log.info("Sending accessory rejection for: {}", accessory.getId());
        emailService.sendAccessoryRejectionNotification(accessory, reason);
    }

    // ==================== IN-APP NOTIFICATIONS ====================

    @Override
    public void createInAppNotification(Account account, String title, String message, String type) {
        inAppNotificationService.createNotification(account, title, message, type);
    }

    @Override
    public void createInAppNotification(Account account, String title, String message, String type, String actionUrl) {
        inAppNotificationService.createNotification(account, title, message, type, actionUrl);
    }

    @Override
    public void sendSystemMaintenanceNotification() {
        log.info("Sending system maintenance notification to all users");
        // Implementation for system-wide notifications
    }

    @Override
    public void sendSecurityAlertNotification(Account account, String alertType) {
        log.info("Sending security alert to: {}", account.getEmail());
        emailService.sendSecurityAlert(account, alertType);
        inAppNotificationService.createNotification(account, "Alerte de sécurité",
                "Activité suspecte détectée sur votre compte", "SECURITY");
    }

    // ==================== SMS NOTIFICATIONS ====================

    @Override
    public void sendBookingReminderSMS(Account account, CaravanBooking booking) {
        if (account.getPhone() != null) {
            smsService.sendBookingReminder(account.getPhone(), booking);
        }
    }

    @Override
    public void sendSecurityCodeSMS(Account account, String code) {
        if (account.getPhone() != null) {
            smsService.sendSecurityCode(account.getPhone(), code);
        }
    }

    @Override
    public void sendPaymentConfirmationSMS(Account account, Order order) {
        if (account.getPhone() != null) {
            smsService.sendPaymentConfirmation(account.getPhone(), order);
        }
    }

    // ==================== PUSH NOTIFICATIONS ====================

    @Override
    public void sendPushNotification(Account account, String title, String message) {
        pushNotificationService.sendToUser(account.getId(), title, message);
    }

    @Override
    public void sendBulkPushNotification(String userRole, String title, String message) {
        pushNotificationService.sendToRole(userRole, title, message);
    }

    // ==================== BULK NOTIFICATIONS ====================

    @Override
    public void sendMarketingEmail(String templateName, Object data) {
        log.info("Sending marketing email with template: {}", templateName);
        emailService.sendMarketingEmail(templateName, data);
    }

    @Override
    public void sendNewsletterToSubscribers(String subject, String content) {
        log.info("Sending newsletter to subscribers");
        emailService.sendNewsletterToSubscribers(subject, content);
    }

    @Override
    public void sendBulkNotificationByRole(String role, String subject, String message) {
        log.info("Sending bulk notification to role: {}", role);
        emailService.sendBulkNotificationByRole(role, subject, message);
    }

    // ==================== HELPER METHODS ====================

    private Account getOrderCustomer(Order order) {
        // Implementation would get customer from order
        // This is a placeholder
        return null;
    }

    private Account getBookingCustomer(CaravanBooking booking) {
        // Implementation would get customer from booking
        // This is a placeholder
        return null;
    }
}

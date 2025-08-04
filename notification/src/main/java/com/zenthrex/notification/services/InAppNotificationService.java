package com.zenthrex.notification.services;

import com.zenthrex.core.entites.user.Account;
import com.zenthrex.core.entites.user.UserNotification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface InAppNotificationService {

    void createNotification(Account account, String title, String message, String type);

    void createNotification(Account account, String title, String message, String type, String actionUrl);

    Page<UserNotification> getUserNotifications(Account account, String type, Boolean isRead, Pageable pageable);

    void markAsRead(Long notificationId, Account account);

    void markAllAsRead(Account account);

    Long getUnreadCount(Account account);

    void deleteOldNotifications();
}

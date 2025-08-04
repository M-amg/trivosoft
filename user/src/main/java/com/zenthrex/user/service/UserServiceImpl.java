package com.zenthrex.user.service;

import com.zenthrex.core.entites.user.*;
import com.zenthrex.core.enums.*;
import com.zenthrex.core.exception.ResourceNotFoundException;
import com.zenthrex.core.repositories.*;
import com.zenthrex.notification.services.NotificationService;
import com.zenthrex.user.dto.*;
import com.zenthrex.user.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final UserActivityRepository userActivityRepository;
    private final UserNotificationRepository userNotificationRepository;
    private final NotificationSettingsRepository notificationSettingsRepository;
    private final PrivacySettingsRepository privacySettingsRepository;
    private final ProUpgradeRequestRepository proUpgradeRequestRepository;
    private final ProfileVerificationRepository profileVerificationRepository;
    private final AgentTaskRepository agentTaskRepository;
    private final UserNoteRepository userNoteRepository;

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final FileUploadService fileUploadService;
    private final NotificationService notificationService;
    private final AuditService auditService;

    // ==================== ADMIN OPERATIONS ====================

    @Override
    public Page<UserDto> getAllUsers(String role, String status, String search, Pageable pageable) {
        log.info("Admin fetching all users with filters - role: {}, status: {}, search: {}", role, status, search);

        Page<Account> users = userRepository.findAllWithFilters(role, status, search, pageable);
        return users.map(userMapper::toDto);
    }

    @Override
    public UserDetailDto getUserById(Long id) {
        log.info("Admin fetching user details for ID: {}", id);

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("User not found with ID: " + id));

        return userMapper.toDetailDto(account);
    }

    @Override
    public void updateUserStatus(Long id, UpdateUserStatusRequest request) {
        log.info("Admin updating user status for ID: {} to status: {}", id, request.status());

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        UserStatus oldStatus = account.getStatus();
        account.setStatus(UserStatus.valueOf(request.status()));
        account.setUpdatedOn(LocalDateTime.now());

        userRepository.save(account);

        // Log user activity
        logUserActivity(account, "STATUS_CHANGED",
                String.format("Status changed from %s to %s. Reason: %s",
                        oldStatus, request.status(), request.reason()));

        // Audit log
        auditService.logUserStatusChange(id, oldStatus.name(), request.status(), request.reason());

        // Send notification to user
        notificationService.sendStatusChangeNotification(account, request.status(), request.reason());
    }

    @Override
    public void updateUserRole(Long id, UpdateUserRoleRequest request) {
        log.info("Admin updating user role for ID: {} to role: {}", id, request.role());

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        RoleEnum oldRole = account.getRole();
        account.setRole(RoleEnum.valueOf(request.role()));
        account.setUpdatedOn(LocalDateTime.now());

        userRepository.save(account);

        // Log user activity
        logUserActivity(account, "ROLE_CHANGED",
                String.format("Role changed from %s to %s. Reason: %s",
                        oldRole, request.role(), request.reason()));

        auditService.logUserRoleChange(id, oldRole.name(), request.role(), request.reason());
    }

    @Override
    public void deleteUser(Long id) {
        log.info("Admin soft deleting user with ID: {}", id);

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        // Prevent deletion of admin users
        if (account.getRole() == RoleEnum.ADMIN) {
            throw new IllegalArgumentException("Cannot delete admin users");
        }

        // Soft delete
        account.setStatus(UserStatus.DELETED);
        account.setUpdatedOn(LocalDateTime.now());
        userRepository.save(account);

        auditService.logUserDeletion(id, getCurrentUserId());
    }

    @Override
    public UserDto createAgent(CreateAgentRequest request) {
        log.info("Admin creating new agent with email: {}", request.email());

        // Check if user already exists
        if (userRepository.findByEmail(request.email()).isPresent()) {
            throw new IllegalArgumentException("User already exists with email: " + request.email());
        }

        Account agent = Account.builder()
                .firstname(request.firstName())
                .lastname(request.lastName())
                .email(request.email())
                .phone(request.phone())
                .password(passwordEncoder.encode(request.password()))
                .role(RoleEnum.AGENT)
                .status(UserStatus.ACTIVE)
                .profileVerified(true)
                .verifiedAt(LocalDateTime.now())
                .verifiedBy(getCurrentUserId())
                .build();

        Account savedAgent = userRepository.save(agent);

        // Create default notification settings
        createDefaultNotificationSettings(savedAgent);

        // Send welcome email with temporary password
        notificationService.sendWelcomeEmail(savedAgent, request.password());

        return userMapper.toDto(savedAgent);
    }

    // ==================== AGENT OPERATIONS ====================

    @Override
    public Page<UserDto> getAllClients(String clientType, String status, String search,
                                       Boolean verified, Pageable pageable) {
        log.info("Agent fetching clients - type: {}, status: {}, search: {}, verified: {}",
                clientType, status, search, verified);

        Page<Account> clients = userRepository.findClientsWithFilters(
                clientType, status, search, verified, pageable);

        return clients.map(userMapper::toDto);
    }

    @Override
    public ClientDetailDto getClientDetails(Long id) {
        log.info("Agent fetching client details for ID: {}", id);

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("Client not found"));

        // Validate client role
        if (account.getRole() != RoleEnum.BUYER && account.getRole() != RoleEnum.SELLER) {
            throw new IllegalArgumentException("User is not a client");
        }

        ClientDetailDto clientDetail = userMapper.toClientDetailDto(account);

        // Add computed fields
        // Note: In real implementation, you'd query actual bookings/orders
        return new ClientDetailDto(
                clientDetail.id(),
                clientDetail.firstName(),
                clientDetail.lastName(),
                clientDetail.email(),
                clientDetail.phone(),
                account.getRole().name(),
                account.getStatus().name(),
                account.getProfileVerified(),
                account.getAvatarUrl(),
                0, // totalBookings - compute from booking repository
                0, // totalOrders - compute from order repository
                "0.00", // totalSpent - compute from order repository
                account.getCreatedOn(),
                account.getLastLoginAt(),
                getUserNotesCount(account.getId().longValue())
        );
    }

    @Override
    public void verifyClientProfile(Long id, VerifyProfileRequest request) {
        log.info("Agent verifying client profile: {} - verified: {}", id, request.verified());

        Account account = userRepository.findById(Math.toIntExact(id))
                .orElseThrow(() -> new ResourceNotFoundException("Client not found"));

        account.setProfileVerified(request.verified());
        account.setVerifiedAt(LocalDateTime.now());
        account.setVerifiedBy(getCurrentUserId());
        account.setVerificationNotes(request.notes());
        account.setUpdatedOn(LocalDateTime.now());

        userRepository.save(account);

        // Log activity
        logUserActivity(account, "PROFILE_VERIFICATION",
                String.format("Profile %s by agent. Notes: %s",
                        request.verified() ? "verified" : "rejected", request.notes()));

        // Send notification
        notificationService.sendProfileVerificationResult(account, request.verified(), request.notes());
    }

    @Override
    public Page<ProfileVerificationDto> getPendingVerifications(Pageable pageable) {
        log.info("Agent fetching pending profile verifications");

        Page<ProfileVerification> verifications = profileVerificationRepository
                .findByStatusOrderBySubmittedAtDesc(VerificationStatus.PENDING, pageable);

        return verifications.map(this::mapToProfileVerificationDto);
    }

    @Override
    public Page<ProUpgradeRequestDto> getProUpgradeRequests(String status, Pageable pageable) {
        log.info("Agent fetching pro upgrade requests - status: {}", status);

        RequestStatus requestStatus = status != null ? RequestStatus.valueOf(status) : null;
        Page<ProUpgradeRequest> requests;

        if (requestStatus != null) {
            requests = proUpgradeRequestRepository.findByStatusOrderByCreatedAtDesc(requestStatus, pageable);
        } else {
            requests = proUpgradeRequestRepository.findAllByOrderByCreatedAtDesc(pageable);
        }

        return requests.map(this::mapToProUpgradeRequestDto);
    }

    @Override
    public ProUpgradeRequestDetailDto getProUpgradeRequestDetails(Long id) {
        log.info("Agent fetching pro upgrade request details for ID: {}", id);

        ProUpgradeRequest request = proUpgradeRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pro upgrade request not found"));

        return mapToProUpgradeRequestDetailDto(request);
    }

    @Override
    public void approveProUpgrade(Long id, ApproveProUpgradeRequest request) {
        log.info("Agent approving pro upgrade request: {}", id);

        ProUpgradeRequest upgradeRequest = proUpgradeRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pro upgrade request not found"));

        if (upgradeRequest.getStatus() != RequestStatus.PENDING) {
            throw new IllegalStateException("Request has already been processed");
        }

        // Update request
        upgradeRequest.setStatus(RequestStatus.APPROVED);
        upgradeRequest.setProcessedAt(LocalDateTime.now());
        upgradeRequest.setProcessedBy(getCurrentUserId());
        upgradeRequest.setProcessingNotes(request.notes());

        // Upgrade user role
        Account account = upgradeRequest.getAccount();
        account.setRole(RoleEnum.SELLER);
        account.setBusinessName(upgradeRequest.getBusinessName());
        account.setBusinessType(upgradeRequest.getBusinessType());
        account.setTaxId(upgradeRequest.getTaxId());
        account.setBusinessAddress(upgradeRequest.getBusinessAddress());
        account.setBusinessPhone(upgradeRequest.getBusinessPhone());
        account.setWebsite(upgradeRequest.getWebsite());
        account.setUpdatedOn(LocalDateTime.now());

        proUpgradeRequestRepository.save(upgradeRequest);
        userRepository.save(account);

        // Log activity
        logUserActivity(account, "PRO_UPGRADE_APPROVED",
                "Account upgraded to Pro status. Notes: " + request.notes());

        // Send notification
        notificationService.sendProUpgradeResult(account, true, request.notes());
    }

    @Override
    public void rejectProUpgrade(Long id, RejectProUpgradeRequest request) {
        log.info("Agent rejecting pro upgrade request: {} - reason: {}", id, request.reason());

        ProUpgradeRequest upgradeRequest = proUpgradeRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pro upgrade request not found"));

        if (upgradeRequest.getStatus() != RequestStatus.PENDING) {
            throw new IllegalStateException("Request has already been processed");
        }

        upgradeRequest.setStatus(RequestStatus.REJECTED);
        upgradeRequest.setProcessedAt(LocalDateTime.now());
        upgradeRequest.setProcessedBy(getCurrentUserId());
        upgradeRequest.setProcessingNotes(request.reason() +
                (request.notes() != null ? ". " + request.notes() : ""));

        proUpgradeRequestRepository.save(upgradeRequest);

        // Send notification
        notificationService.sendProUpgradeResult(upgradeRequest.getAccount(), false, request.reason());
    }

    // ==================== CLIENT OPERATIONS ====================

    @Override
    public UserProfileDto getCurrentUserProfile() {
        Account currentAccount = getCurrentUser();
        log.info("Fetching profile for user: {}", currentAccount.getEmail());

        return userMapper.toProfileDto(currentAccount);
    }

    @Override
    public UserProfileDto updateProfile(UpdateProfileRequest request) {
        Account currentAccount = getCurrentUser();
        log.info("Updating profile for user: {}", currentAccount.getEmail());

        // Update user fields
        if (request.firstName() != null) currentAccount.setFirstname(request.firstName());
        if (request.lastName() != null) currentAccount.setLastname(request.lastName());
        if (request.phone() != null) currentAccount.setPhone(request.phone());
        if (request.dateOfBirth() != null) currentAccount.setDateOfBirth(request.dateOfBirth());
        if (request.address() != null) currentAccount.setAddress(request.address());
        if (request.city() != null) currentAccount.setCity(request.city());
        if (request.country() != null) currentAccount.setCountry(request.country());

        currentAccount.setUpdatedOn(LocalDateTime.now());

        Account updatedAccount = userRepository.save(currentAccount);

        // Log activity
        logUserActivity(currentAccount, "PROFILE_UPDATED", "User updated their profile information");

        auditService.logProfileUpdate(currentAccount.getId());

        return userMapper.toProfileDto(updatedAccount);
    }

    @Override
    public void changePassword(ChangePasswordRequest request) {
        Account currentAccount = getCurrentUser();
        log.info("Changing password for user: {}", currentAccount.getEmail());

        // Verify current password
        if (!passwordEncoder.matches(request.currentPassword(), currentAccount.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }

        // Verify new password confirmation
        if (!request.newPassword().equals(request.confirmPassword())) {
            throw new IllegalArgumentException("Password confirmation does not match");
        }

        currentAccount.setPassword(passwordEncoder.encode(request.newPassword()));
        currentAccount.setUpdatedOn(LocalDateTime.now());
        userRepository.save(currentAccount);

        // Log activity
        logUserActivity(currentAccount, "PASSWORD_CHANGED", "User changed their password");

        auditService.logPasswordChange(currentAccount.getId());
        notificationService.sendPasswordChangeConfirmation(currentAccount);
    }

    @Override
    public Page<NotificationDto> getUserNotifications(String type, Boolean isRead, Pageable pageable) {
        Account currentAccount = getCurrentUser();
        log.info("Client fetching notifications - type: {}, isRead: {}", type, isRead);

        NotificationType notificationType = type != null ? NotificationType.valueOf(type) : null;
        Page<UserNotification> notifications = userNotificationRepository
                .findUserNotificationsWithFilters(currentAccount, notificationType, isRead, pageable);

        return notifications.map(this::mapToNotificationDto);
    }

    @Override
    public void markNotificationAsRead(Long notificationId) {
        Account currentAccount = getCurrentUser();
        log.info("Client marking notification {} as read", notificationId);

        int updated = userNotificationRepository.markAsRead(notificationId, currentAccount, LocalDateTime.now());
        if (updated == 0) {
            throw new ResourceNotFoundException("Notification not found or doesn't belong to user");
        }
    }

    @Override
    public NotificationSettingsDto getNotificationSettings() {
        Account currentAccount = getCurrentUser();
        log.info("Client fetching notification settings");

        NotificationSettings settings = notificationSettingsRepository.findByUser(currentAccount)
                .orElseGet(() -> createDefaultNotificationSettings(currentAccount));

        return mapToNotificationSettingsDto(settings);
    }

    @Override
    public NotificationSettingsDto updateNotificationSettings(UpdateNotificationSettingsRequest request) {
        Account currentAccount = getCurrentUser();
        log.info("Client updating notification settings");

        NotificationSettings settings = notificationSettingsRepository.findByUser(currentAccount)
                .orElseGet(() -> createDefaultNotificationSettings(currentAccount));

        // Update settings
        if (request.emailNotifications() != null) settings.setEmailNotifications(request.emailNotifications());
        if (request.smsNotifications() != null) settings.setSmsNotifications(request.smsNotifications());
        if (request.pushNotifications() != null) settings.setPushNotifications(request.pushNotifications());
        if (request.marketingEmails() != null) settings.setMarketingEmails(request.marketingEmails());
        if (request.typePreferences() != null) settings.setTypePreferences(request.typePreferences());
        if (request.frequency() != null) settings.setFrequency(NotificationFrequency.valueOf(request.frequency()));
        if (request.quietHoursStart() != null) settings.setQuietHoursStart(request.quietHoursStart());
        if (request.quietHoursEnd() != null) settings.setQuietHoursEnd(request.quietHoursEnd());

        settings.setUpdatedAt(LocalDateTime.now());

        NotificationSettings updated = notificationSettingsRepository.save(settings);
        return mapToNotificationSettingsDto(updated);
    }

    @Override
    public void requestProUpgrade(ProUpgradeRequestDto request) {
        Account currentAccount = getCurrentUser();
        log.info("Processing pro upgrade request for user: {}", currentAccount.getEmail());

        // Validate user is eligible (standard client)
        if (currentAccount.getRole() != RoleEnum.BUYER) {
            throw new IllegalArgumentException("Only standard clients can request pro upgrade");
        }

        // Check if user already has pending request
        List<RequestStatus> pendingStatuses = Arrays.asList(RequestStatus.PENDING, RequestStatus.IN_REVIEW);
        if (proUpgradeRequestRepository.existsByUserAndStatusIn(currentAccount, pendingStatuses)) {
            throw new IllegalArgumentException("You already have a pending pro upgrade request");
        }

        // Create pro upgrade request
        ProUpgradeRequest upgradeRequest = ProUpgradeRequest.builder()
                .account(currentAccount)
                .businessName(request.businessName())
                .businessType(request.businessType())
                .taxId(request.taxId())
                .businessAddress(request.businessAddress())
                .businessPhone(request.businessPhone())
                .website(request.website())
                .yearsOfExperience(request.yearsOfExperience())
                .reason(request.reason())
                .status(RequestStatus.PENDING)
                .build();

        proUpgradeRequestRepository.save(upgradeRequest);

        // Log activity
        logUserActivity(currentAccount, "PRO_UPGRADE_REQUESTED",
                "User requested pro upgrade. Business: " + request.businessName());

        auditService.logProUpgradeRequest(currentAccount.getId());
        notificationService.createInAppNotification(currentAccount,
                "Pro Upgrade Request Submitted",
                "Your pro upgrade request has been submitted and is under review",
                "UPGRADE");
    }

    // ==================== HELPER METHODS ====================

    private Account getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("Current user not found"));
    }

    private Integer getCurrentUserId() {
        return getCurrentUser().getId();
    }

    private void logUserActivity(Account account, String activityType, String description) {
        UserActivity activity = UserActivity.builder()
                .account(account)
                .activityType(activityType)
                .description(description)
                .ipAddress("127.0.0.1") // Get from request context in real implementation
                .userAgent("System") // Get from request context
                .metadata(new HashMap<>())
                .build();

        userActivityRepository.save(activity);
    }

    private NotificationSettings createDefaultNotificationSettings(Account account) {
        NotificationSettings settings = NotificationSettings.builder()
                .account(account)
                .emailNotifications(true)
                .smsNotifications(false)
                .pushNotifications(true)
                .marketingEmails(true)
                .frequency(NotificationFrequency.INSTANT)
                .build();

        return notificationSettingsRepository.save(settings);
    }

    private Integer getUserNotesCount(Long userId) {
        Account account = userRepository.findById(Math.toIntExact(userId))
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
        return Math.toIntExact(userNoteRepository.countByUser(account));
    }

    // ==================== MAPPING METHODS ====================

    private ProfileVerificationDto mapToProfileVerificationDto(ProfileVerification verification) {
        return new ProfileVerificationDto(
                verification.getId(),
                userMapper.toDto(verification.getAccount()),
                verification.getVerificationType().name(),
                verification.getStatus().name(),
                List.of(), // documents - implement when document management is ready
                verification.getNotes(),
                verification.getSubmittedAt(),
                verification.getReviewedAt(),
                verification.getReviewedBy()
        );
    }

    private ProUpgradeRequestDto mapToProUpgradeRequestDto(ProUpgradeRequest request) {
        return new ProUpgradeRequestDto(
                request.getId(),
                userMapper.toDto(request.getAccount()),
                request.getBusinessName(),
                request.getBusinessType(),
                request.getTaxId(),
                request.getBusinessAddress(),
                request.getBusinessPhone(),
                request.getWebsite(),
                request.getYearsOfExperience(),
                request.getReason(),
                request.getStatus().name(),
                request.getProcessingNotes(),
                request.getCreatedAt(),
                request.getProcessedAt(),
                request.getProcessedBy()
        );
    }

    private ProUpgradeRequestDetailDto mapToProUpgradeRequestDetailDto(ProUpgradeRequest request) {
        ClientDetailDto userDetail = getClientDetails(request.getAccount().getId().longValue());

        BusinessInfoDto businessInfo = new BusinessInfoDto(
                request.getBusinessName(),
                request.getBusinessType(),
                request.getTaxId(),
                request.getBusinessAddress(),
                request.getBusinessPhone(),
                request.getWebsite(),
                request.getYearsOfExperience()
        );

        return new ProUpgradeRequestDetailDto(
                request.getId(),
                userDetail,
                businessInfo,
                request.getStatus().name(),
                request.getProcessingNotes(),
                List.of(), // documents
                List.of(), // timeline
                request.getCreatedAt(),
                request.getProcessedAt(),
                request.getProcessedBy() != null ?
                        userMapper.toDto(userRepository.findById(request.getProcessedBy()).orElse(null)) : null
        );
    }

    private NotificationDto mapToNotificationDto(UserNotification notification) {
        return new NotificationDto(
                notification.getId(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getNotificationType().name(),
                notification.getPriority().name(),
                notification.getIsRead(),
                notification.getActionUrl(),
                notification.getMetadata(),
                notification.getCreatedAt(),
                notification.getReadAt()
        );
    }

    private NotificationSettingsDto mapToNotificationSettingsDto(NotificationSettings settings) {
        return new NotificationSettingsDto(
                settings.getEmailNotifications(),
                settings.getSmsNotifications(),
                settings.getPushNotifications(),
                settings.getMarketingEmails(),
                settings.getTypePreferences(),
                settings.getFrequency().name(),
                settings.getQuietHoursStart(),
                settings.getQuietHoursEnd()
        );
    }

    // ==================== PLACEHOLDER IMPLEMENTATIONS ====================
    // These methods will be implemented in subsequent phases

    @Override
    public Page<UserDto> searchUsers(String query, String role, String status,
                                     String registeredFrom, String registeredTo, Pageable pageable) {
        throw new UnsupportedOperationException("Advanced search not yet implemented - Phase 2");
    }

    @Override
    public UserStatisticsDto getUserStatistics(String period) {
        throw new UnsupportedOperationException("User statistics implementation - Phase 2 Dashboard module");
    }

    @Override
    public byte[] exportUsers(String format, String role, String status) {
        throw new UnsupportedOperationException("Export functionality - Phase 2 Dashboard module");
    }

    @Override
    public BulkUpdateResultDto bulkUpdateUsers(BulkUpdateUsersRequest request) {
        throw new UnsupportedOperationException("Bulk operations - Phase 2");
    }

    @Override
    public void suspendClient(Long id, SuspendUserRequest request) {
        throw new UnsupportedOperationException("Suspension workflow - Phase 2");
    }

    @Override
    public void reactivateClient(Long id, ReactivateUserRequest request) {
        throw new UnsupportedOperationException("Reactivation workflow - Phase 2");
    }

    @Override
    public Page<UserActivityDto> getClientActivity(Long id, String activityType, Pageable pageable) {
        throw new UnsupportedOperationException("Activity tracking - Phase 2");
    }

    @Override
    public UserNoteDto addClientNote(Long id, CreateUserNoteRequest request) {
        throw new UnsupportedOperationException("Note management - Phase 2");
    }

    @Override
    public Page<UserNoteDto> getClientNotes(Long id, Pageable pageable) {
        throw new UnsupportedOperationException("Note management - Phase 2");
    }

    @Override
    public void sendMessageToClient(Long id, SendMessageRequest request) {
        throw new UnsupportedOperationException("Messaging system - Phase 2");
    }

    @Override
    public AgentStatisticsDto getAgentStatistics(String period) {
        throw new UnsupportedOperationException("Agent statistics - Phase 2 Dashboard module");
    }

    @Override
    public Page<TaskDto> getAssignedTasks(String status, String priority, Pageable pageable) {
        throw new UnsupportedOperationException("Task management - Phase 2");
    }

    @Override
    public void updateTaskStatus(Long taskId, UpdateTaskStatusRequest request) {
        throw new UnsupportedOperationException("Task management - Phase 2");
    }

    @Override
    public ProfileVerificationStatusDto getVerificationStatus() {
        throw new UnsupportedOperationException("Verification status - Phase 2 Validation module");
    }

    @Override
    public void submitProfileVerification(SubmitVerificationRequest request) {
        throw new UnsupportedOperationException("Profile verification - Phase 2 Validation module");
    }

    @Override
    public ProUpgradeStatusDto getProUpgradeStatus() {
        throw new UnsupportedOperationException("Pro upgrade status - Phase 2");
    }

    @Override
    public ClientDashboardStatsDto getDashboardStats(String period) {
        throw new UnsupportedOperationException("Dashboard stats - Phase 2 Dashboard module");
    }

    @Override
    public AvatarUploadResponseDto uploadAvatar(MultipartFile file) {
        throw new UnsupportedOperationException("File upload - Phase 2 File Management module");
    }

    @Override
    public void deleteAvatar() {
        throw new UnsupportedOperationException("File management - Phase 2 File Management module");
    }

    @Override
    public Page<UserActivityDto> getAccountActivity(String activityType, String dateFrom,
                                                    String dateTo, Pageable pageable) {
        throw new UnsupportedOperationException("Activity tracking - Phase 2");
    }

    @Override
    public PrivacySettingsDto updatePrivacySettings(UpdatePrivacySettingsRequest request) {
        throw new UnsupportedOperationException("Privacy settings - Phase 2");
    }

    @Override
    public PrivacySettingsDto getPrivacySettings() {
        throw new UnsupportedOperationException("Privacy settings - Phase 2");
    }

    @Override
    public void requestAccountDeletion(DeleteAccountRequest request) {
        throw new UnsupportedOperationException("Account deletion - Phase 2");
    }

    @Override
    public byte[] exportPersonalData(String format) {
        throw new UnsupportedOperationException("Data export - Phase 2");
    }

    @Override
    public TwoFactorStatusDto getTwoFactorStatus() {
        throw new UnsupportedOperationException("2FA - Phase 3 Security enhancements");
    }

    @Override
    public TwoFactorSetupDto enableTwoFactor() {
        throw new UnsupportedOperationException("2FA - Phase 3 Security enhancements");
    }

    @Override
    public void confirmTwoFactor(ConfirmTwoFactorRequest request) {
        throw new UnsupportedOperationException("2FA - Phase 3 Security enhancements");
    }

    @Override
    public void disableTwoFactor(DisableTwoFactorRequest request) {
        throw new UnsupportedOperationException("2FA - Phase 3 Security enhancements");
    }

    @Override
    public BackupCodesDto generateBackupCodes() {
        throw new UnsupportedOperationException("2FA - Phase 3 Security enhancements");
    }

    @Override
    public Page<UserSessionDto> getConnectedSessions(Pageable pageable) {
        throw new UnsupportedOperationException("Session management - Phase 3 Security enhancements");
    }

    @Override
    public void revokeSession(String sessionId) {
        throw new UnsupportedOperationException("Session management - Phase 3 Security enhancements");
    }

    @Override
    public void revokeAllSessions() {
        throw new UnsupportedOperationException("Session management - Phase 3 Security enhancements");
    }
}
package com.zenthrex.core.repositories;

import com.zenthrex.core.entites.user.Account;
import com.zenthrex.core.entites.user.PrivacySettings;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PrivacySettingsRepository extends JpaRepository<PrivacySettings, Long> {

    Optional<PrivacySettings> findByUser(Account account);

    boolean existsByUser(Account account);
}

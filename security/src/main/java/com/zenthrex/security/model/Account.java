package com.zenthrex.security.model;

import lombok.Getter;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.stream.Collectors;

@Getter
@Setter
public class Account extends com.zenthrex.core.entites.user.Account implements UserDetails {

    public Account(com.zenthrex.core.entites.user.Account account) {
        super();
        this.setId(account.getId());
        this.setFirstname(account.getFirstname());
        this.setLastname(account.getLastname());
        this.setPhone(account.getPhone());
        this.setEmail(account.getEmail());
        this.setPassword(account.getPassword());
        this.setStatus(account.getStatus());
        this.setCreatedOn(account.getCreatedOn());
        this.setRole(account.getRole());
        this.setTokens(account.getTokens());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        var authorities = super.getRole().getPermissions().stream()
                .map(permission -> new SimpleGrantedAuthority(permission.getPermission()))
                .collect(Collectors.toList());
        authorities.add(new SimpleGrantedAuthority("ROLE_" + super.getRole().name()));
        return authorities;
    }

    @Override
    public String getUsername() {
        return super.getEmail();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public String getPassword() {
        return super.getPassword();
    }
}
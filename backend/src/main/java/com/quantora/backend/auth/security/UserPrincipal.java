package com.quantora.backend.auth.security;

import com.quantora.backend.user.entity.Role;
import com.quantora.backend.user.entity.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class UserPrincipal implements UserDetails {

    private final Long id;
    private final String email;
    private final String password;
    private final Role role;
    private final boolean enabled;
    private final boolean emailVerified;
    private final int authVersion;
    private final boolean anonymous;

    private UserPrincipal(
            Long id,
            String email,
            String password,
            Role role,
            boolean enabled,
            boolean emailVerified,
            int authVersion,
            boolean anonymous
    ) {
        this.id = id;
        this.email = email;
        this.password = password;
        this.role = role;
        this.enabled = enabled;
        this.emailVerified = emailVerified;
        this.authVersion = authVersion;
        this.anonymous = anonymous;
    }

    public static UserPrincipal from(User user) {
        return new UserPrincipal(
                user.getId(),
                user.getEmail(),
                user.getPassword(),
                user.getRole(),
                user.getDeletedAt() == null,
                user.isEmailVerified(),
                user.getAuthVersion(),
                user.isAnonymous()
        );
    }

    public Long getId() {
        return id;
    }

    public Role getRole() {
        return role;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public int getAuthVersion() {
        return authVersion;
    }

    public boolean isAnonymous() {
        return anonymous;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return email;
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
        return enabled;
    }
}

package com.securedata.sdshare.security;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.User;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The signed-in user. {@code role} is the ACTIVE MODE of this session: DATA_OWNER or AUTHORIZED_USER
 * (switchable with one click), or ADMIN. Employees of a company always stay in Data Owner mode and carry the
 * extra authority ROLE_COMPANY_EMPLOYEE, which closes the pages for direct sharing and requests.
 */
public class AppUserDetails implements UserDetails {

    private final Long id;
    private final String email;
    private final String passwordHash;
    private final String fullName;
    private final Role role;
    private final boolean canSwitch;
    private final boolean employee;
    private final boolean enabled;
    private final long lockUntilMillis;

    public AppUserDetails(User user) {
        this(user, user.getRole());
    }

    public AppUserDetails(User user, Role mode) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.passwordHash = user.getPasswordHash();
        this.fullName = user.getFullName();
        this.employee = user.isEmployee();
        this.canSwitch = user.getRole() != Role.ADMIN && !employee;
        this.role = user.getRole() == Role.ADMIN ? Role.ADMIN : (employee ? Role.DATA_OWNER : mode);
        this.enabled = user.isEnabled();
        this.lockUntilMillis = user.getLockUntilMillis();
    }

    public Long getId() { return id; }
    public String getFullName() { return fullName; }
    public Role getRole() { return role; }
    public String getRoleLabel() { return role.getLabel(); }
    public boolean isCanSwitch() { return canSwitch; }
    public boolean isEmployee() { return employee; }
    public String getInitial() { return fullName.isEmpty() ? "?" : fullName.substring(0, 1).toUpperCase(); }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name()));
        if (employee) {
            authorities.add(new SimpleGrantedAuthority("ROLE_COMPANY_EMPLOYEE"));
        }
        return authorities;
    }

    @Override public String getPassword() { return passwordHash; }
    @Override public String getUsername() { return email; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return lockUntilMillis < System.currentTimeMillis(); }
    @Override public boolean isCredentialsNonExpired() { return true; }
    @Override public boolean isEnabled() { return enabled; }
}
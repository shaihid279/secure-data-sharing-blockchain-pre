package com.securedata.sdshare.web;

import com.securedata.sdshare.service.PasswordPolicy;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class RegisterForm {

    @Pattern(regexp = "INDIVIDUAL|COMPANY", message = "Choose Individual or Company.")
    private String accountKind = "INDIVIDUAL";

    @Size(max = 150, message = "Company name must be at most 150 characters.")
    private String companyName;

    @NotBlank(message = "Full name is required.")
    @Size(max = 100, message = "Full name must be at most 100 characters.")
    private String fullName;

    @NotBlank(message = "E-mail address is required.")
    @Email(message = "Enter a valid e-mail address.")
    @Size(max = 150, message = "E-mail address is too long.")
    private String email;

    @Size(max = 120, message = "Organization must be at most 120 characters.")
    private String organization;

    @Pattern(regexp = "DATA_OWNER|AUTHORIZED_USER", message = "Choose an account type.")
    private String role = "DATA_OWNER";

    @NotBlank(message = "Password is required.")
    @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
    private String password;

    @NotBlank(message = "Please confirm the password.")
    private String confirmPassword;

    public String getAccountKind() { return accountKind; }
    public void setAccountKind(String accountKind) { this.accountKind = accountKind; }
    public String getCompanyName() { return companyName; }
    public void setCompanyName(String companyName) { this.companyName = companyName; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getOrganization() { return organization; }
    public void setOrganization(String organization) { this.organization = organization; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getConfirmPassword() { return confirmPassword; }
    public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
}
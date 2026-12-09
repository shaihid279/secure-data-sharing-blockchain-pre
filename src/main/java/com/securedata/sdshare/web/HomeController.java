package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.service.UserService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class HomeController {

    private final UserService userService;

    public HomeController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/login")
    public String login() {
        return "login";
    }

    @GetMapping("/register")
    public String registerForm(Model model) {
        model.addAttribute("form", new RegisterForm());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterForm form, BindingResult result,
                           RedirectAttributes redirect) {
        boolean company = "COMPANY".equals(form.getAccountKind());
        if (company && (form.getCompanyName() == null || form.getCompanyName().isBlank())) {
            result.rejectValue("companyName", "required", "Company name is required for a company account.");
        }
        if (!result.hasFieldErrors("password") && !result.hasFieldErrors("confirmPassword")
                && !form.getPassword().equals(form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "mismatch", "Passwords do not match.");
        }
        if (result.hasErrors()) {
            return "register";
        }
        try {
            Role startMode = Role.valueOf(form.getRole());
            if (company) {
                userService.registerCompany(form.getFullName(), form.getEmail(), form.getCompanyName(),
                        form.getPassword(), startMode);
            } else {
                userService.register(form.getFullName(), form.getEmail(), form.getOrganization(),
                        form.getPassword(), startMode);
            }
        } catch (IllegalArgumentException e) {
            result.rejectValue(company && e.getMessage().contains("ompany") ? "companyName" : "email", "invalid", e.getMessage());
            return "register";
        }
        redirect.addFlashAttribute("flashSuccess", company
                ? "Company account created. You are the company head and can add employees after you sign in."
                : "Account created. A PRE key pair was generated for you. Please sign in.");
        return "redirect:/login";
    }

    @GetMapping("/dashboard")
    public String dashboard(@AuthenticationPrincipal AppUserDetails principal) {
        return switch (principal.getRole()) {
            case DATA_OWNER -> "redirect:/owner/dashboard";
            case AUTHORIZED_USER -> "redirect:/user/dashboard";
            case ADMIN -> "redirect:/admin/dashboard";
        };
    }
}
package com.securedata.sdshare.web;

import com.securedata.sdshare.model.Company;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.security.AppUserDetails;
import com.securedata.sdshare.security.SessionKeys;
import com.securedata.sdshare.service.CompanyService;
import com.securedata.sdshare.service.FileService;
import com.securedata.sdshare.service.TransferService;
import com.securedata.sdshare.service.UserService;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** The company module. It is only usable by company heads and employees, and ignored by individual accounts. */
@Controller
@RequestMapping("/company")
public class CompanyController {

    private final UserService users;
    private final CompanyService companyService;
    private final TransferService transferService;
    private final FileService files;

    public CompanyController(UserService users, CompanyService companyService, TransferService transferService,
                             FileService files) {
        this.users = users;
        this.companyService = companyService;
        this.transferService = transferService;
        this.files = files;
    }

    @GetMapping
    public String overview(@AuthenticationPrincipal AppUserDetails principal, Model model, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        if (!me.isCompanyMember()) {
            return notACompany(redirect);
        }
        Company company = me.getCompany();
        model.addAttribute("me", me);
        model.addAttribute("company", company);
        model.addAttribute("head", companyService.headOf(company));
        model.addAttribute("employees", companyService.employees(company));
        model.addAttribute("isHead", me.isCompanyHead());
        if (me.isCompanyHead()) {
            model.addAttribute("awaiting", transferService.awaitingConfirmation(me).size());
            model.addAttribute("incoming", transferService.incoming(me).size());
        } else {
            model.addAttribute("myOpen", transferService.mine(me).stream().filter(t -> t.getStatus().isOpen()).count());
        }
        return "company/dashboard";
    }

    // ---------------------------------------------------------------- employees (head only)

    @GetMapping("/employees")
    public String employees(@AuthenticationPrincipal AppUserDetails principal, Model model, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        if (!me.isCompanyHead()) {
            return notAHead(redirect);
        }
        model.addAttribute("company", me.getCompany());
        model.addAttribute("employees", companyService.employees(me.getCompany()));
        return "company/employees";
    }

    @PostMapping("/employees")
    public String addEmployee(@AuthenticationPrincipal AppUserDetails principal, @RequestParam String fullName,
                              @RequestParam String email, @RequestParam String department,
                              @RequestParam String temporaryPassword, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            User employee = companyService.addEmployee(me, fullName, email, department, temporaryPassword);
            redirect.addFlashAttribute("flashSuccess", "Employee " + employee.getFullName()
                    + " was added. Give them the e-mail address and the temporary password. They should change the password after the first sign-in.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/employees";
    }

    @PostMapping("/employees/{id}/status")
    public String employeeStatus(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                                 @RequestParam boolean enabled, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            companyService.setEmployeeEnabled(me, id, enabled);
            redirect.addFlashAttribute("flashSuccess", "The employee account was " + (enabled ? "enabled." : "disabled."));
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/employees";
    }

    // ---------------------------------------------------------------- transfers

    @GetMapping("/transfers")
    public String transfers(@AuthenticationPrincipal AppUserDetails principal, Model model, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        if (!me.isCompanyMember()) {
            return notACompany(redirect);
        }
        Company company = me.getCompany();
        model.addAttribute("company", company);
        model.addAttribute("isHead", me.isCompanyHead());
        model.addAttribute("myFiles", files.ownedBy(me));
        model.addAttribute("companyChoices", companyService.otherCompanies(company));
        model.addAttribute("myTransfers", transferService.mine(me));
        if (me.isCompanyHead()) {
            model.addAttribute("awaiting", transferService.awaitingConfirmation(me));
            model.addAttribute("incoming", transferService.incoming(me));
            model.addAttribute("history", transferService.history(me));
            model.addAttribute("employees", companyService.employees(company).stream().filter(User::isEnabled).toList());
        }
        return "company/transfers";
    }

    @PostMapping("/transfers")
    public String propose(@AuthenticationPrincipal AppUserDetails principal, @RequestParam Long fileId,
                          @RequestParam Long recipientCompanyId, @RequestParam(required = false) String department,
                          @RequestParam(required = false) String message, HttpSession session,
                          RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.propose(me, fileId, recipientCompanyId, department, message, SessionKeys.requireSecret(session));
            redirect.addFlashAttribute("flashSuccess", me.isCompanyHead()
                    ? "The file was encrypted again and delivered to the head of the receiving company."
                    : "Your transfer was sent to your company head for confirmation.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException | ResponseStatusException e) {
            redirect.addFlashAttribute("flashError", messageOf(e));
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/cancel")
    public String cancel(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.cancel(me, id);
            redirect.addFlashAttribute("flashSuccess", "The transfer was cancelled.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/confirm")
    public String confirm(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                          HttpSession session, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.confirm(me, id, SessionKeys.requireSecret(session));
            redirect.addFlashAttribute("flashSuccess", "Confirmed. The file was encrypted again and delivered to the head of the receiving company.");
        } catch (IllegalArgumentException | IllegalStateException | AccessDeniedException | ResponseStatusException e) {
            redirect.addFlashAttribute("flashError", messageOf(e));
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/decline")
    public String decline(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                          @RequestParam String reason, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.decline(me, id, reason);
            redirect.addFlashAttribute("flashSuccess", "The transfer was declined and the employee was informed.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/forward")
    public String forward(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                          @RequestParam Long employeeId, @RequestParam(required = false) String note,
                          HttpSession session, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.forward(me, id, employeeId, note, SessionKeys.requireSecret(session));
            redirect.addFlashAttribute("flashSuccess", "The file was encrypted for the employee and forwarded.");
        } catch (IllegalArgumentException | IllegalStateException | ResponseStatusException e) {
            redirect.addFlashAttribute("flashError", messageOf(e));
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/keep")
    public String keep(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                       RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.keep(me, id);
            redirect.addFlashAttribute("flashSuccess", "The file stays in your own files.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/transfers";
    }

    @PostMapping("/transfers/{id}/refuse")
    public String refuse(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id,
                         @RequestParam String reason, RedirectAttributes redirect) {
        User me = users.requireActive(principal.getId());
        try {
            transferService.refuse(me, id, reason);
            redirect.addFlashAttribute("flashSuccess", "The transfer was refused and the received copy was deleted.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirect.addFlashAttribute("flashError", e.getMessage());
        }
        return "redirect:/company/transfers";
    }

    private static String messageOf(Exception e) {
        return e instanceof ResponseStatusException status && status.getReason() != null ? status.getReason() : e.getMessage();
    }

    private static String notACompany(RedirectAttributes redirect) {
        redirect.addFlashAttribute("flashError", "The company module is only for company accounts.");
        return "redirect:/dashboard";
    }

    private static String notAHead(RedirectAttributes redirect) {
        redirect.addFlashAttribute("flashError", "Only the company head can manage employees.");
        return "redirect:/company";
    }
}
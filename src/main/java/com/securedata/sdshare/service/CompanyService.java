package com.securedata.sdshare.service;

import com.securedata.sdshare.model.Company;
import com.securedata.sdshare.model.CompanyRole;
import com.securedata.sdshare.model.Role;
import com.securedata.sdshare.model.TxType;
import com.securedata.sdshare.model.User;
import com.securedata.sdshare.repository.CompanyRepository;
import com.securedata.sdshare.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/** Company accounts: one head and any number of employees, each employee in a department. */
@Service
public class CompanyService {

    private final CompanyRepository companies;
    private final UserRepository users;
    private final UserService userService;
    private final BlockchainService chain;
    private final NotificationService notifications;
    private final int maxEmployees;

    public CompanyService(CompanyRepository companies, UserRepository users, UserService userService,
                          BlockchainService chain, NotificationService notifications,
                          @Value("${app.company.max-employees:25}") int maxEmployees) {
        this.companies = companies;
        this.users = users;
        this.userService = userService;
        this.chain = chain;
        this.notifications = notifications;
        this.maxEmployees = maxEmployees;
    }

    public Company requireCompany(User user) {
        if (!user.isCompanyMember()) {
            throw new IllegalStateException("Your account does not belong to a company.");
        }
        return user.getCompany();
    }

    public User requireHead(User user) {
        if (!user.isCompanyHead()) {
            throw new IllegalStateException("Only the head of the company can do this.");
        }
        return user;
    }

    public User headOf(Company company) {
        return users.findFirstByCompanyAndCompanyRoleAndEnabledTrue(company, CompanyRole.HEAD)
                .orElseThrow(() -> new IllegalStateException("The company '" + company.getName() + "' has no active head."));
    }

    public List<User> employees(Company company) {
        return users.findByCompanyAndCompanyRoleOrderByFullNameAsc(company, CompanyRole.EMPLOYEE);
    }

    public List<Company> otherCompanies(Company mine) {
        return companies.findAllByOrderByNameAsc().stream().filter(c -> !c.getId().equals(mine.getId())).toList();
    }

    /** The head creates the login of an employee. The employee should change the temporary password after the first sign-in. */
    public User addEmployee(User head, String fullName, String email, String department, String temporaryPassword) {
        requireHead(head);
        Company company = head.getCompany();
        String dept = department == null ? "" : department.trim();
        if (dept.isEmpty() || dept.length() > 100) {
            throw new IllegalArgumentException("Department is required and must be at most 100 characters.");
        }
        if (fullName == null || fullName.isBlank() || email == null || email.isBlank()) {
            throw new IllegalArgumentException("Name and e-mail address are required.");
        }
        if (!PasswordPolicy.isStrong(temporaryPassword)) {
            throw new IllegalArgumentException("The temporary password must be strong. " + PasswordPolicy.MESSAGE);
        }
        if (users.countByCompanyAndCompanyRole(company, CompanyRole.EMPLOYEE) >= maxEmployees) {
            throw new IllegalStateException("A company can have at most " + maxEmployees + " employees.");
        }
        User employee = userService.createUser(fullName, email, company.getName(), temporaryPassword, Role.DATA_OWNER);
        employee.setCompany(company);
        employee.setCompanyRole(CompanyRole.EMPLOYEE);
        employee.setDepartment(dept);
        employee = users.save(employee);
        chain.record(TxType.EMPLOYEE_ADDED, null, head.getId(), head.getEmail(), employee.getEmail(),
                "Employee added to '" + company.getName() + "', department " + dept);
        return employee;
    }

    public void setEmployeeEnabled(User head, Long employeeId, boolean enabled) {
        requireHead(head);
        User employee = users.findById(employeeId).orElseThrow(() -> new IllegalArgumentException("Employee not found."));
        if (!employee.isEmployee() || !employee.getCompany().getId().equals(head.getCompany().getId())) {
            throw new IllegalArgumentException("This person is not an employee of your company.");
        }
        employee.setEnabled(enabled);
        users.save(employee);
        chain.record(TxType.USER_STATUS_CHANGED, null, head.getId(), head.getEmail(), employee.getEmail(),
                "Employee account " + (enabled ? "enabled" : "disabled") + " by the company head");
        notifications.notify(head, "Employee " + employee.getFullName() + " was " + (enabled ? "enabled." : "disabled."),
                "/company/employees");
    }
}
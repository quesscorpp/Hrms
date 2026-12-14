package com.hrms.backend.config;

import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.OrganizationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "app.seed.demo-employees", havingValue = "true")
public class DemoEmployeeSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoEmployeeSeeder.class);

    private static final String[] FIRST_NAMES = {
            "Aarav", "Ananya", "Vivaan", "Diya", "Aditya", "Priya", "Rohan", "Sneha", "Karthik", "Meera",
            "Arjun", "Kavya", "Vikram", "Neha", "Siddharth", "Pooja", "Nikhil", "Divya", "Rahul", "Swathi"
    };

    private static final String[] LAST_NAMES = {
            "Sharma", "Reddy", "Nair", "Patel", "Verma", "Rao", "Iyer", "Gupta", "Kulkarni", "Menon"
    };

    private static final String[] DEPARTMENTS = {
            "Engineering", "Human Resources", "Finance", "Sales", "Operations", "Product"
    };

    private static final String[] DESIGNATIONS = {
            "Software Engineer", "HR Specialist", "Finance Analyst", "Account Executive", "Operations Lead", "Product Manager"
    };

    private static final String[] STATES = {
            "Karnataka", "Telangana", "Maharashtra", "Tamil Nadu", "Andhra Pradesh"
    };

    private final EmployeeRepository employeeRepository;
    private final OrganizationRepository organizationRepository;

    public DemoEmployeeSeeder(EmployeeRepository employeeRepository,
                              OrganizationRepository organizationRepository) {
        this.employeeRepository = employeeRepository;
        this.organizationRepository = organizationRepository;
    }

    @Override
    public void run(String... args) {
        Set<String> existingCodes = new HashSet<>();
        employeeRepository.findAll().forEach(e -> {
            if (e.getEmployeeCode() != null) {
                existingCodes.add(e.getEmployeeCode().toUpperCase());
            }
        });

        List<Organization> orgs = organizationRepository.findAll();
        Organization defaultOrg = orgs.isEmpty() ? null : orgs.get(0);

        int created = 0;
        for (int i = 1; i <= 60; i++) {
            String code = String.format("EMP-DEMO-%03d", i);
            if (existingCodes.contains(code)) {
                continue;
            }

            int deptIdx = (i - 1) % DEPARTMENTS.length;
            Employee emp = new Employee();
            emp.setEmployeeCode(code);
            emp.setFirstName(FIRST_NAMES[(i - 1) % FIRST_NAMES.length]);
            emp.setLastName(LAST_NAMES[(i - 1) % LAST_NAMES.length]);
            emp.setEmail(String.format("demo.emp%03d@hrms-demo.local", i));
            emp.setPhone(String.format("98765%05d", i));
            emp.setDateOfBirth(LocalDate.of(1990 + (i % 10), ((i - 1) % 12) + 1, ((i - 1) % 25) + 1));
            emp.setGender(i % 2 == 0 ? "FEMALE" : "MALE");
            emp.setDepartment(DEPARTMENTS[deptIdx]);
            emp.setDesignation(DESIGNATIONS[deptIdx]);
            emp.setStatus("ACTIVE");
            emp.setJoiningDate(LocalDate.of(2024, ((i - 1) % 12) + 1, ((i - 1) % 25) + 1));
            emp.setEmploymentType(i % 10 == 0 ? "CONTRACT" : "FULL_TIME");
            emp.setState(STATES[(i - 1) % STATES.length]);
            if (defaultOrg != null) {
                emp.setOrganization(defaultOrg);
            }

            employeeRepository.save(emp);
            created++;
        }

        log.info("DemoEmployeeSeeder finished: created {} new demo employees (target 60).", created);
    }
}
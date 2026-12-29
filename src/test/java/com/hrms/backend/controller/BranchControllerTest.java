package com.hrms.backend.controller;

import com.hrms.backend.entity.Branch;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.BranchRepository;
import com.hrms.backend.repository.OrganizationRepository;
import jakarta.persistence.Persistence;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:branch-controller-test;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.open-in-view=false",
        "spring.flyway.enabled=false",
        "app.queue.worker.enabled=false"
})
class BranchControllerTest {

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private BranchRepository branchRepository;

    @Test
    void getAllBranches_serializesOrganizationWithoutLazyInitError() throws Exception {
        Organization org = new Organization();
        org.setName("Quess Test Org");
        org.setWeeklyOffDays("SATURDAY,SUNDAY");
        Organization savedOrg = organizationRepository.save(org);

        Branch branch = new Branch();
        branch.setName("Hyderabad HQ");
        branch.setLocation("Hyderabad");
        branch.setOrganization(savedOrg);
        branchRepository.save(branch);

        List<Branch> fetched = branchRepository.findAll();
        assertFalse(fetched.isEmpty());
        assertTrue(Persistence.getPersistenceUtil().isLoaded(fetched.get(0).getOrganization()),
                "Branch.organization must be eagerly loaded to avoid LazyInitializationException");

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
        mockMvc.perform(get("/api/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.name == 'Hyderabad HQ')].organization.name", hasItem("Quess Test Org")));
    }
}
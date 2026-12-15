package com.hrms.backend.controller;

import com.hrms.backend.entity.Candidate;
import com.hrms.backend.entity.Employee;
import com.hrms.backend.entity.JobOpening;
import com.hrms.backend.entity.Organization;
import com.hrms.backend.repository.CandidateRepository;
import com.hrms.backend.repository.EmployeeRepository;
import com.hrms.backend.repository.JobOpeningRepository;
import com.hrms.backend.repository.OrganizationRepository;
import com.hrms.backend.service.S3Service;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CandidateControllerTest {

    @Mock private CandidateRepository candidateRepository;
    @Mock private JobOpeningRepository jobOpeningRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private OrganizationRepository organizationRepository;
    @Mock private S3Service s3Service;

    @InjectMocks
    private CandidateController controller;

    @Test
    void getAll_create_updateStatus_andConvertCandidate() throws IOException {
        when(candidateRepository.findAll()).thenReturn(List.of(new Candidate()));
        assertEquals(1, controller.getAllCandidates().getBody().size());

        JobOpening job = new JobOpening();
        when(jobOpeningRepository.findById(4L)).thenReturn(Optional.of(job));

        MockMultipartFile file = new MockMultipartFile("file", "cv.pdf", "application/pdf", "pdf".getBytes());
        when(s3Service.uploadFile(file, "resumes/")).thenReturn("https://bucket/resumes/cv.pdf");
        when(candidateRepository.save(any(Candidate.class))).thenAnswer(inv -> {
            Candidate c = inv.getArgument(0);
            c.setId(20L);
            return c;
        });

        ResponseEntity<Candidate> created = controller.createCandidate(
                file, "Bhaskara Varma", "varma@hrms.test", "9999999999", 4L);
        assertEquals(HttpStatus.OK, created.getStatusCode());
        assertEquals("APPLIED", created.getBody().getStatus());

        Candidate existing = created.getBody();
        when(candidateRepository.findById(20L)).thenReturn(Optional.of(existing));

        ResponseEntity<Candidate> statusResp = controller.updateCandidateStatus(20L, Map.of("status", "shortlisted"));
        assertEquals("SHORTLISTED", statusResp.getBody().getStatus());

        Organization org = new Organization();
        org.setId(1L);
        when(organizationRepository.findAll()).thenReturn(List.of(org));
        when(employeeRepository.save(any(Employee.class))).thenAnswer(inv -> inv.getArgument(0));

        ResponseEntity<Employee> empResp = controller.convertCandidateToEmployee(20L);
        assertEquals(HttpStatus.OK, empResp.getStatusCode());
        assertEquals("Bhaskara", empResp.getBody().getFirstName());
        assertEquals("Varma", empResp.getBody().getLastName());
        assertEquals("CONVERTED", existing.getStatus());
    }
}
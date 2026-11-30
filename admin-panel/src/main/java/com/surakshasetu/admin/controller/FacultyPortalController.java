package com.surakshasetu.admin.controller;

import com.surakshasetu.admin.entity.Student;
import com.surakshasetu.admin.security.FacultyRequestSigner;
import com.surakshasetu.admin.service.StudentService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import org.springframework.web.util.UriComponentsBuilder;

@Controller
public class FacultyPortalController {

    @Value("${faculty.service.url:http://localhost:8082}")
    private String facultyServiceUrl;

    @Value("${lostfound.service.url:http://localhost:8085}")
    private String lostFoundServiceUrl;

    @Value("${complaints.service.url}")
    private String complaintsServiceUrl;

   

    private final RestTemplate restTemplate = new RestTemplate();
    @Autowired
    private FacultyRequestSigner facultyRequestSigner;

     @Autowired
    private StudentService studentService;

    @GetMapping("/faculty-portal/login")
    public String facultyLogin() {
        return "faculty-portal/login";
    }

    @PostMapping("/faculty-portal/login")
    public String processFacultyLogin(
            @RequestParam("email") String email,
            @RequestParam("password") String password,
            HttpServletRequest request,
            HttpServletResponse response,
            Model model) {

        try {
            Map<String, String> loginData = Map.of(
                    "email", email,
                    "password", password
            );

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);

            HttpEntity<Map<String, String>> entity =
                    new HttpEntity<>(loginData, headers);

            ResponseEntity<Map> apiResponse = restTemplate.postForEntity(
                    facultyServiceUrl + "/api/faculty/login",
                    entity,
                    Map.class
            );

            Map<String, Object> responseBody = apiResponse.getBody();

            if (responseBody == null || !responseBody.containsKey("faculty")) {
                model.addAttribute("loginError", "Invalid email or password.");
                return "faculty-portal/login";
            }

            Map<String, Object> faculty =
                    (Map<String, Object>) responseBody.get("faculty");

            Authentication authentication =
                    new UsernamePasswordAuthenticationToken(
                            email,
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_FACULTY"))
                    );

            SecurityContext context =
                    SecurityContextHolder.createEmptyContext();

            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);

            HttpSession session = request.getSession(true);
            session.setAttribute("faculty", faculty);

            new HttpSessionSecurityContextRepository()
                    .saveContext(context, request, response);

            return "redirect:/faculty-portal/dashboard";

        } catch (RestClientException e) {
            model.addAttribute(
                    "loginError",
                    "Login failed. Please check your email and password."
            );
            return "faculty-portal/login";
        }
    }


    @PostMapping("/faculty-portal/logout")
        public String facultyLogout(
                HttpServletRequest request,
                HttpServletResponse response,
                Authentication authentication) {

        new SecurityContextLogoutHandler()
                .logout(request, response, authentication);

        return "redirect:/faculty-portal/login?logout";
        }

    @GetMapping("/faculty-portal/dashboard")
    public String facultyDashboard(HttpSession session, Model model) {

        Object facultyObject = session.getAttribute("faculty");

        if (!(facultyObject instanceof Map)) {
            return "redirect:/faculty-portal/login";
        }

        Map<String, Object> faculty =
                (Map<String, Object>) facultyObject;

        Object idObject = faculty.get("id");

        if (!(idObject instanceof Number)) {
            return "redirect:/faculty-portal/login";
        }

        Long facultyId = ((Number) idObject).longValue();

        String firstName = String.valueOf(
                faculty.getOrDefault("firstName", "")
        );

        String middleName = String.valueOf(
                faculty.getOrDefault("middleName", "")
        );

        String lastName = String.valueOf(
                faculty.getOrDefault("lastName", "")
        );

        String facultyName = (firstName + " " + middleName + " " + lastName)
                .replaceAll("\\s+", " ")
                .trim();

        String department = String.valueOf(
                faculty.getOrDefault("department", "")
        );

        List<Map<String, Object>> complaints = new ArrayList<>();

        try {
            String requestUri =
        "/api/complaints/faculty/" + facultyId;

String apiUrl = complaintsServiceUrl + requestUri;

HttpHeaders apiHeaders = facultyRequestSigner.createHeaders(
        facultyId,
        "GET",
        requestUri
);

HttpEntity<Void> apiEntity = new HttpEntity<>(apiHeaders);

ResponseEntity<List> apiResult = restTemplate.exchange(
        URI.create(apiUrl),
        org.springframework.http.HttpMethod.GET,
        apiEntity,
        List.class
);

List<?> apiResponse = apiResult.getBody();

            if (apiResponse != null) {
                for (Object item : apiResponse) {
                    if (item instanceof Map<?, ?>) {
                        Map<String, Object> complaint = new java.util.HashMap<>();

                        ((Map<?, ?>) item).forEach((key, value) ->
                                complaint.put(String.valueOf(key), value)
                        );

                        complaints.add(complaint);
                    }
                }
            }

        } catch (RestClientException e) {
            model.addAttribute(
                    "dashboardError",
                    "Unable to load complaints. Please try again."
            );
        }

        long progressCount = complaints.stream()
                .filter(c -> "IN_PROGRESS".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        long resolvedCount = complaints.stream()
                .filter(c -> "RESOLVED".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        long rejectedCount = complaints.stream()
                .filter(c -> "REJECTED".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        List<Map<String, Object>> recentComplaints =
                complaints.size() > 5
                        ? new ArrayList<>(complaints.subList(0, 5))
                        : complaints;

        model.addAttribute("facultyName", facultyName);
        model.addAttribute("facultyDepartment", department);

        model.addAttribute("assignedCount", complaints.size());
        model.addAttribute("progressCount", progressCount);
        model.addAttribute("resolvedCount", resolvedCount);
        model.addAttribute("rejectedCount", rejectedCount);

        model.addAttribute("recentComplaints", recentComplaints);

        return "faculty-portal/dashboard";
    }

    
        @GetMapping("/faculty-portal/complaints")
        public String facultyComplaints(HttpSession session, Model model) {

        Object facultyObject = session.getAttribute("faculty");

        if (!(facultyObject instanceof Map)) {
                return "redirect:/faculty-portal/login";
        }

        Map<String, Object> faculty =
                (Map<String, Object>) facultyObject;

        Object idObject = faculty.get("id");

        if (!(idObject instanceof Number)) {
                return "redirect:/faculty-portal/login";
        }

        Long facultyId = ((Number) idObject).longValue();

        List<Map<String, Object>> complaints = new ArrayList<>();

        try {
                String requestUri = "/api/complaints/faculty/" + facultyId;

                String apiUrl = complaintsServiceUrl + requestUri;

                HttpHeaders headers = facultyRequestSigner.createHeaders(
                        facultyId,
                        "GET",
                        requestUri
                );

                HttpEntity<Void> entity = new HttpEntity<>(headers);

                ResponseEntity<List> response = restTemplate.exchange(
                        URI.create(apiUrl),
                        org.springframework.http.HttpMethod.GET,
                        entity,
                        List.class
                );

                List<?> apiResponse = response.getBody();

                if (apiResponse != null) {

                for (Object item : apiResponse) {

                        if (item instanceof Map<?, ?>) {

                        Map<String, Object> complaint = new HashMap<>();

                        ((Map<?, ?>) item).forEach((key, value) ->
                                complaint.put(String.valueOf(key), value)
                        );

                        // Fetch Student Details
                        Object studentIdObject = complaint.get("studentId");

                        String studentName = "Student";
                        String enrollmentNo = "Not available";

                        if (studentIdObject != null) {
                                try {
                                Long studentId = Long.valueOf(
                                        studentIdObject.toString()
                                );

                                Student student =
                                        studentService.getStudentById(studentId);

                                if (student != null) {

                                        studentName = (
                                                student.getFirstName() + " " +
                                                (student.getMiddleName() != null
                                                        ? student.getMiddleName() + " "
                                                        : "") +
                                                student.getLastName()
                                        ).replaceAll("\\s+", " ").trim();

                                        enrollmentNo = student.getEnrollmentNo();
                                }

                                } catch (Exception e) {
                                System.out.println(
                                        "Student not found for ID: " +
                                        studentIdObject
                                );
                                }
                        }

                        complaint.put("studentName", studentName);
                        complaint.put("enrollmentNo", enrollmentNo);

                        complaints.add(complaint);
                        }
                }
                }

        } catch (RestClientException e) {

                model.addAttribute(
                        "complaintsError",
                        "Unable to load complaints. Please try again."
                );

                System.out.println("Complaints API Error: " + e.getMessage());
        }

        // Complaint Statistics
        long allCount = complaints.size();

        long assignedCount = complaints.stream()
                .filter(c -> "ASSIGNED".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        long progressCount = complaints.stream()
                .filter(c -> "IN_PROGRESS".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        long resolvedCount = complaints.stream()
                .filter(c -> "RESOLVED".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        long rejectedCount = complaints.stream()
                .filter(c -> "REJECTED".equalsIgnoreCase(
                        String.valueOf(c.get("status"))))
                .count();

        model.addAttribute("complaints", complaints);
        model.addAttribute("allCount", allCount);
        model.addAttribute("assignedCount", assignedCount);
        model.addAttribute("progressCount", progressCount);
        model.addAttribute("resolvedCount", resolvedCount);
        model.addAttribute("rejectedCount", rejectedCount);

        return "faculty-portal/complaints";
        }


    @GetMapping("/faculty-portal/complaint-details")
public String facultyComplaintDetails(
        @RequestParam("id") Long id,
        HttpSession session,
        Model model) {

    Object facultyObject = session.getAttribute("faculty");

    if (!(facultyObject instanceof Map)) {
        return "redirect:/faculty-portal/login";
    }

    Map<String, Object> faculty = (Map<String, Object>) facultyObject;

    Object idObject = faculty.get("id");

    if (!(idObject instanceof Number)) {
        return "redirect:/faculty-portal/login";
    }

    Long facultyId = ((Number) idObject).longValue();

    try {
        String requestUri = "/api/complaints/" + id;
        String apiUrl = complaintsServiceUrl + requestUri;

        HttpHeaders headers = facultyRequestSigner.createHeaders(
                facultyId, "GET", requestUri
        );

        HttpEntity<Void> entity = new HttpEntity<>(headers);

        ResponseEntity<Map> response = restTemplate.exchange(
                URI.create(apiUrl),
                org.springframework.http.HttpMethod.GET,
                entity,
                Map.class
        );

        Map<String, Object> complaint = response.getBody();

        if (complaint == null) {
            model.addAttribute("detailsError", "Complaint not found.");
            return "faculty-portal/complaint-details";
        }

        Object assignedId = complaint.get("assignedFacultyId");

        if (!(assignedId instanceof Number)
                || ((Number) assignedId).longValue() != facultyId) {
            model.addAttribute("detailsError",
                    "This complaint is not assigned to your account.");
            return "faculty-portal/complaint-details";
        }

        String studentName = "Student";
        String enrollmentNo = "Not available";

        Object studentIdObject = complaint.get("studentId");

        if (studentIdObject != null) {
            try {
                Long studentId = Long.valueOf(studentIdObject.toString());

                Student student = studentService.getStudentById(studentId);

                if (student != null) {
                    studentName = (
                            student.getFirstName() + " " +
                            (student.getMiddleName() != null
                                    ? student.getMiddleName() + " " : "") +
                            student.getLastName()
                    ).replaceAll("\\s+", " ").trim();

                    enrollmentNo = student.getEnrollmentNo();
                }
            } catch (Exception e) {
                System.out.println("Student lookup failed: " + e.getMessage());
            }
        }

        model.addAttribute("complaint", complaint);
        model.addAttribute("studentName", studentName);
        model.addAttribute("enrollmentNo", enrollmentNo);

    } catch (RestClientException e) {
        model.addAttribute("detailsError",
                "Unable to load complaint details. Please try again.");
        System.out.println("Complaint Details API Error: " + e.getMessage());
    }

    return "faculty-portal/complaint-details";
}

    @GetMapping("/faculty-portal/update-complaint")
public String updateFacultyComplaint(
        @RequestParam("id") Long id,
        HttpSession session,
        Model model) {

    Object facultyObject = session.getAttribute("faculty");

    if (!(facultyObject instanceof Map)) {
        return "redirect:/faculty-portal/login";
    }

    Map<String, Object> faculty = (Map<String, Object>) facultyObject;
    Object idObject = faculty.get("id");

    if (!(idObject instanceof Number)) {
        return "redirect:/faculty-portal/login";
    }

    Long facultyId = ((Number) idObject).longValue();

    try {
        String requestUri = "/api/complaints/" + id;
        String apiUrl = complaintsServiceUrl + requestUri;

        HttpHeaders headers = facultyRequestSigner.createHeaders(
                facultyId, "GET", requestUri
        );

        ResponseEntity<Map> response = restTemplate.exchange(
                URI.create(apiUrl),
                org.springframework.http.HttpMethod.GET,
                new HttpEntity<>(headers),
                Map.class
        );

        Map<String, Object> complaint = response.getBody();

        if (complaint == null ||
                !(complaint.get("assignedFacultyId") instanceof Number) ||
                ((Number) complaint.get("assignedFacultyId")).longValue() != facultyId) {

            model.addAttribute("updateError",
                    "Complaint not found or not assigned to your account.");

            return "faculty-portal/update-complaint";
        }

        String studentName = "Student";
        Object studentIdObject = complaint.get("studentId");

        if (studentIdObject != null) {
            try {
                Student student = studentService.getStudentById(
                        Long.valueOf(studentIdObject.toString())
                );

                if (student != null) {
                    studentName = (
                            student.getFirstName() + " " +
                            (student.getMiddleName() != null
                                    ? student.getMiddleName() + " " : "") +
                            student.getLastName()
                    ).replaceAll("\\s+", " ").trim();
                }
            } catch (Exception e) {
                System.out.println("Student lookup failed: " + e.getMessage());
            }
        }

        model.addAttribute("complaint", complaint);
        model.addAttribute("studentName", studentName);

    } catch (RestClientException e) {
        model.addAttribute("updateError",
                "Unable to load complaint. Please try again.");
        System.out.println("Update page API error: " + e.getMessage());
    }

    return "faculty-portal/update-complaint";
}


        @PostMapping("/faculty-portal/update-complaint")
        public String saveFacultyComplaintUpdate(
                @RequestParam("id") Long id,
                @RequestParam("status") String status,
                @RequestParam(value = "resolutionNote", required = false) String resolutionNote,
                @RequestParam(value = "rejectionReason", required = false) String rejectionReason,
                HttpSession session,
                Model model) {

        Object facultyObject = session.getAttribute("faculty");

        if (!(facultyObject instanceof Map)) {
                return "redirect:/faculty-portal/login";
        }

        Map<String, Object> faculty = (Map<String, Object>) facultyObject;
        Object idObject = faculty.get("id");

        if (!(idObject instanceof Number)) {
                return "redirect:/faculty-portal/login";
        }

        Long facultyId = ((Number) idObject).longValue();

        List<String> allowedStatuses = List.of(
                "PENDING", "ASSIGNED", "IN_PROGRESS", "RESOLVED", "REJECTED"
        );

        if (!allowedStatuses.contains(status)) {
                model.addAttribute("updateError", "Invalid complaint status.");
                return loadUpdateComplaint(id, facultyId, model);
        }

        if ("RESOLVED".equals(status) &&
                (resolutionNote == null || resolutionNote.trim().isEmpty())) {
                model.addAttribute("updateError", "Resolution Note is required.");
                return loadUpdateComplaint(id, facultyId, model);
        }

        if ("REJECTED".equals(status) &&
                (rejectionReason == null || rejectionReason.trim().isEmpty())) {
                model.addAttribute("updateError", "Rejection Reason is required.");
                return loadUpdateComplaint(id, facultyId, model);
        }

        try {
                // Verify complaint belongs to this faculty
                String getUri = "/api/complaints/" + id;

                HttpHeaders getHeaders = facultyRequestSigner.createHeaders(
                        facultyId, "GET", getUri
                );

                ResponseEntity<Map> getResponse = restTemplate.exchange(
                        URI.create(complaintsServiceUrl + getUri),
                        org.springframework.http.HttpMethod.GET,
                        new HttpEntity<>(getHeaders),
                        Map.class
                );

                Map<?, ?> existingComplaint = getResponse.getBody();

                if (existingComplaint == null ||
                        !(existingComplaint.get("assignedFacultyId") instanceof Number) ||
                        ((Number) existingComplaint.get("assignedFacultyId")).longValue() != facultyId) {
                model.addAttribute("updateError",
                        "You are not authorized to update this complaint.");
                return "faculty-portal/update-complaint";
                }

                // Prepare update API request
                UriComponentsBuilder uriBuilder = UriComponentsBuilder
                        .fromPath("/api/complaints/" + id + "/details")
                        .queryParam("status", status);

                if ("RESOLVED".equals(status)) {
                uriBuilder.queryParam("resolutionNote", resolutionNote.trim());
                }

                if ("REJECTED".equals(status)) {
                uriBuilder.queryParam("rejectionReason", rejectionReason.trim());
                }

                String requestUri = uriBuilder.build().encode().toUriString();

                HttpHeaders headers = facultyRequestSigner.createHeaders(
                        facultyId, "PUT", requestUri
                );

                restTemplate.exchange(
                        URI.create(complaintsServiceUrl + requestUri),
                        org.springframework.http.HttpMethod.PUT,
                        new HttpEntity<>(headers),
                        Map.class
                );

                return "redirect:/faculty-portal/complaint-details?id=" + id + "&updated=true";

        } catch (RestClientException e) {
                model.addAttribute("updateError",
                        "Unable to update complaint. Please try again.");
                System.out.println("Complaint update API error: " + e.getMessage());

                return loadUpdateComplaint(id, facultyId, model);
        }
        }


        private String loadUpdateComplaint(
                Long id, Long facultyId, Model model) {

        try {
                String requestUri = "/api/complaints/" + id;

                HttpHeaders headers = facultyRequestSigner.createHeaders(
                        facultyId, "GET", requestUri
                );

                ResponseEntity<Map> response = restTemplate.exchange(
                        URI.create(complaintsServiceUrl + requestUri),
                        org.springframework.http.HttpMethod.GET,
                        new HttpEntity<>(headers),
                        Map.class
                );

                Map<String, Object> complaint = response.getBody();

                if (complaint != null &&
                        complaint.get("assignedFacultyId") instanceof Number &&
                        ((Number) complaint.get("assignedFacultyId")).longValue() == facultyId) {

                String studentName = "Student";
                Object studentIdObject = complaint.get("studentId");

                if (studentIdObject != null) {
                        try {
                        Student student = studentService.getStudentById(
                                Long.valueOf(studentIdObject.toString())
                        );

                        if (student != null) {
                                studentName = (
                                        student.getFirstName() + " " +
                                        (student.getMiddleName() != null
                                                ? student.getMiddleName() + " " : "") +
                                        student.getLastName()
                                ).replaceAll("\\s+", " ").trim();
                        }
                        } catch (Exception ignored) {
                        }
                }

                model.addAttribute("complaint", complaint);
                model.addAttribute("studentName", studentName);
                }

        } catch (RestClientException e) {
                model.addAttribute("updateError", "Unable to reload complaint details.");
        }

        return "faculty-portal/update-complaint";
        }
    
@GetMapping("/faculty-portal/profile")
public String facultyProfile(HttpSession session, Model model) {

    Object facultyObject = session.getAttribute("faculty");

    if (!(facultyObject instanceof Map)) {
        return "redirect:/faculty-portal/login";
    }

    Map<String, Object> faculty =
            (Map<String, Object>) facultyObject;

    String firstName = String.valueOf(
            faculty.getOrDefault("firstName", "")
    );

    String middleName = String.valueOf(
            faculty.getOrDefault("middleName", "")
    );

    String lastName = String.valueOf(
            faculty.getOrDefault("lastName", "")
    );

    String facultyName = (firstName + " " + middleName + " " + lastName)
            .replaceAll("\\s+", " ")
            .trim();

    model.addAttribute("facultyName", facultyName);
    model.addAttribute("facultyCode",
            faculty.get("facultyCode") != null
                    ? faculty.get("facultyCode") : "Not available");

    model.addAttribute("facultyEmail",
            faculty.get("email") != null
                    ? faculty.get("email") : "Not available");

    model.addAttribute("facultyMobile",
            faculty.get("mobile") != null
                    ? faculty.get("mobile") : "Not available");

    model.addAttribute("facultyDepartment",
            faculty.get("department") != null
                    ? faculty.get("department") : "Not available");

    model.addAttribute("facultyDesignation",
            faculty.get("designation") != null
                    ? faculty.get("designation") : "Not available");

    return "faculty-portal/profile";
}


    @GetMapping("/faculty-portal/lost-found")
public String facultyLostFound(Model model) {

    String apiUrl = lostFoundServiceUrl + "/api/lost-found";

    try {

        List<?> items = restTemplate.getForObject(
                apiUrl,
                List.class
        );

        List<Map<String, Object>> updatedItems = new ArrayList<>();

        if (items != null) {

            for (Object item : items) {

                if (item instanceof Map<?, ?>) {

                    Map<String, Object> itemMap = new HashMap<>();

                    ((Map<?, ?>) item).forEach((key, value) ->
                            itemMap.put(String.valueOf(key), value)
                    );

                    Object studentIdObject = itemMap.get("studentId");

                    String studentName = "Student";

                    if (studentIdObject != null) {

                        try {

                            Long studentId = Long.valueOf(
                                    studentIdObject.toString()
                            );

                            Student student =
                                    studentService.getStudentById(studentId);

                            if (student != null) {

                                studentName = (
                                        student.getFirstName() + " " +
                                        (student.getMiddleName() != null
                                                ? student.getMiddleName() + " "
                                                : "") +
                                        student.getLastName()
                                ).replaceAll("\\s+", " ").trim();
                            }

                        } catch (Exception e) {
                            System.out.println(
                                    "Student not found for ID: " +
                                    studentIdObject
                            );
                        }
                    }

                    itemMap.put("studentName", studentName);

                    updatedItems.add(itemMap);
                }
            }
        }

        model.addAttribute("lostFoundItems", updatedItems);

    } catch (RestClientException e) {

        model.addAttribute(
                "lostFoundItems",
                Collections.emptyList()
        );

        model.addAttribute(
                "lostFoundError",
                "Unable to load Lost & Found items."
        );
    }

    return "faculty-portal/lost-found";
}

    @GetMapping("/faculty-portal/forgot-password")
    public String forgotPassword() {
        return "faculty-portal/forgot-password";
    }
}

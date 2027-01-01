package com.campusconnect.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateProjectRequest {
    @NotBlank(message = "Project title is required")
    private String title;

    @NotBlank(message = "Domain is required (e.g. IoT, AI/ML, Web Application)")
    private String domain;

    @NotBlank @jakarta.validation.constraints.Size(max=5000)
    private String description;
    private String guideName;
    @NotBlank private String guideUserId;
    @NotBlank @jakarta.validation.constraints.Size(max=500) private String teamMembers;
    private String githubUrl;
    private String demoUrl;
}

package com.campusconnect.service;

import com.campusconnect.dto.CreateProjectRequest;
import com.campusconnect.dto.ProjectDto;
import com.campusconnect.dto.UpdateProjectRequest;
import com.campusconnect.exception.ResourceNotFoundException;
import com.campusconnect.exception.UnauthorizedException;
import com.campusconnect.model.Project;
import com.campusconnect.model.ProjectStatus;
import com.campusconnect.model.StudentProfile;
import com.campusconnect.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final com.campusconnect.repository.UserRepository users;

    @Transactional(readOnly = true)
    public List<java.util.Map<String,String>> guides(StudentProfile student) {
        return users.findByInstitutionId(student.getInstitutionId()).stream()
            .filter(u -> u.getRole()==com.campusconnect.model.Role.ROLE_FACULTY && "ACTIVE".equals(u.getStatus()) && student.getDepartment().equals(u.getDepartment()))
            .map(u -> java.util.Map.of("id",u.getId(),"name",u.getUsername())).toList();
    }

    @Transactional(readOnly = true)
    public List<ProjectDto> getStudentProjects(StudentProfile student) {
        List<Project> projects = projectRepository.findByStudentOrderByCreatedAtDesc(student);
        return projects.stream().map(this::mapToDto).collect(Collectors.toList());
    }

    @Transactional
    public ProjectDto createProject(StudentProfile student, CreateProjectRequest request) {
        var guide = users.findById(request.getGuideUserId()).filter(u -> u.getRole()==com.campusconnect.model.Role.ROLE_FACULTY && "ACTIVE".equals(u.getStatus()) && student.getInstitutionId().equals(u.getInstitutionId()) && student.getDepartment().equals(u.getDepartment()))
            .orElseThrow(() -> new com.campusconnect.exception.BadRequestException("Choose an assigned faculty guide"));
        Project project = Project.builder()
                .institutionId(student.getInstitutionId())
                .student(student)
                .title(request.getTitle())
                .domain(request.getDomain())
                .description(request.getDescription())
                .guideName(guide.getUsername()).guideUserId(guide.getId())
                .teamMembers(request.getTeamMembers() != null ? request.getTeamMembers() : student.getFirstName() + " " + student.getLastName())
                .githubUrl(request.getGithubUrl())
                .demoUrl(request.getDemoUrl())
                .status(ProjectStatus.PROPOSED)
                .createdAt(LocalDateTime.now())
                .build();

        Project saved = projectRepository.save(project);
        return mapToDto(saved);
    }

    @Transactional
    public ProjectDto updateProject(StudentProfile student, String projectId, UpdateProjectRequest request) {
        Project project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ResourceNotFoundException("Project not found with ID: " + projectId));

        if (!project.getStudent().getId().equals(student.getId())) {
            throw new UnauthorizedException("Cannot modify project belonging to another student");
        }

        if (java.util.List.of(ProjectStatus.APPROVED, ProjectStatus.SUBMITTED, ProjectStatus.FACULTY_REVIEW, ProjectStatus.HOD_REVIEW).contains(project.getStatus())) throw new com.campusconnect.exception.BadRequestException("Project is under review or approved; editing is locked");
        if (request.getTitle() != null) project.setTitle(request.getTitle());
        if (request.getDomain() != null) project.setDomain(request.getDomain());
        if (request.getDescription() != null) project.setDescription(request.getDescription());

        if (request.getTeamMembers() != null) project.setTeamMembers(request.getTeamMembers());
        if (request.getGithubUrl() != null) project.setGithubUrl(request.getGithubUrl());
        if (request.getDemoUrl() != null) project.setDemoUrl(request.getDemoUrl());
        if (request.getStatus() != null && request.getStatus() != project.getStatus()) {
            if (project.getStatus() == ProjectStatus.IN_PROGRESS && request.getStatus() == ProjectStatus.SUBMITTED) project.setStatus(ProjectStatus.SUBMITTED);
            else throw new com.campusconnect.exception.BadRequestException("Only authorized reviewers can change approval status");
        }

        Project saved = projectRepository.save(project);
        return mapToDto(saved);
    }

    private ProjectDto mapToDto(Project p) {
        return ProjectDto.builder()
                .id(p.getId())
                .title(p.getTitle())
                .domain(p.getDomain())
                .description(p.getDescription())
                .guideName(p.getGuideName()).guideUserId(p.getGuideUserId()).reviewRemarks(p.getReviewRemarks())
                .teamMembers(p.getTeamMembers())
                .githubUrl(p.getGithubUrl())
                .demoUrl(p.getDemoUrl())
                .status(p.getStatus())
                .createdAt(p.getCreatedAt())
                .build();
    }
}

package edu.rural.learning.api;

import java.nio.charset.StandardCharsets;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import edu.rural.learning.config.AuthenticatedUser;
import edu.rural.learning.service.StudentContentService;
import edu.rural.learning.service.StudentContentService.CompletionResponse;
import edu.rural.learning.service.StudentContentService.ContentReferenceDownload;
import edu.rural.learning.service.StudentContentService.LearningContentResponse;

@RestController
@RequestMapping("/api/student")
@PreAuthorize("hasRole('STUDENT')")
public class StudentContentController {

    private final StudentContentService contentService;

    public StudentContentController(StudentContentService contentService) {
        this.contentService = contentService;
    }

    @GetMapping("/learning-objectives/{objectiveId}/content")
    public LearningContentResponse getContent(
            @PathVariable long objectiveId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return contentService.getContent(objectiveId, principal.getId());
    }

    @GetMapping("/learning-content-references/{referenceId}")
    public ResponseEntity<byte[]> downloadReference(@PathVariable long referenceId) {
        ContentReferenceDownload file = contentService.getContentReference(referenceId);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(file.contentType()));
        headers.setContentLength(file.data().length);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(file.fileName(), StandardCharsets.UTF_8).build());
        headers.set("X-Content-Type-Options", "nosniff");
        return ResponseEntity.ok().headers(headers).body(file.data());
    }

    @PostMapping("/learning-objectives/{objectiveId}/complete")
    public CompletionResponse markComplete(
            @PathVariable long objectiveId, @AuthenticationPrincipal AuthenticatedUser principal) {
        return contentService.markObjectiveComplete(objectiveId, principal.getId());
    }
}

package com.kyclite.common.dto;

import com.kyclite.common.enums.SubjectType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** One name to be screened: the applicant entity itself, or one of its beneficial owners. */
public record ScreeningSubjectDto(
        @NotBlank @Size(max = 300) String name,
        @NotNull SubjectType subjectType) {
}

package com.studytracker.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.studytracker.form.StudyRecordForm;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

@Component
class StudyRecordInputValidator {
    private final Validator validator;

    StudyRecordInputValidator(Validator validator) {
        this.validator = validator;
    }

    StudyRecordForm readForm(MultiValueMap<String, String> params, String ownerId) {
        return new StudyRecordForm(ownerId, params.getFirst("studyDate"), params.getFirst("durationMinutes"),
                params.getFirst("memo"), params.getFirst("category"), params.getFirst("materialId"));
    }

    Map<String, String> validate(StudyRecordForm form, MultiValueMap<String, String> params) {
        var errors = new HashMap<String, String>();
        validator.validate(form).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        form.checkFields(errors);
        for (String field : List.of("certificationId", "studyDate", "durationMinutes", "memo", "category", "materialId")) {
            if (params.getOrDefault(field, List.of()).size() > 1) {
                errors.put(field, "値は1つだけ指定してください");
            }
        }
        return errors;
    }

}

package com.studytracker.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.studytracker.entity.StudyCategory;
import com.studytracker.service.CertificationService;
import com.studytracker.service.StudyRecordService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;

import static com.studytracker.controller.TimerRegistrations.State;

@Controller
@RequestMapping("/study-timer")
public class StudyTimerController {
    private final CertificationService certifications;
    private final StudyRecordService records;
    private final StudyRecordInputValidator validator;
    private final TimerRegistrations registrations;

    public StudyTimerController(CertificationService certifications, StudyRecordService records,
                                StudyRecordInputValidator validator, TimerRegistrations registrations) {
        this.certifications = certifications;
        this.records = records;
        this.validator = validator;
        this.registrations = registrations;
    }

    @GetMapping
    String timer(Model model) {
        model.addAttribute("timerPage", true);
        model.addAttribute("options", certifications.list());
        model.addAttribute("categories", StudyCategory.values());
        return "study-timer";
    }

    @PostMapping("/registration-token")
    @ResponseBody
    Map<String, String> token(@RequestParam UUID requestId) {
        UUID token = registrations.issue(requestId);
        return token == null ? status(requestId) : Map.of("token", token.toString());
    }

    @GetMapping("/registration-status")
    @ResponseBody
    Map<String, String> status(@RequestParam UUID requestId) {
        return Map.of("state", registrations.status(requestId).name());
    }

    @PostMapping("/register")
    @ResponseBody
    Map<String, ?> register(@RequestParam UUID requestId, @RequestParam UUID token,
                            @RequestParam MultiValueMap<String, String> params) {
        if (!registrations.begin(requestId, token)) return status(requestId);
        var form = validator.readForm(params, params.getFirst("certificationId"));
        var errors = validator.validate(form, params);
        for (String key : List.of("requestId", "token", "elapsedMs")) {
            if (params.getOrDefault(key, List.of()).size() != 1) errors.put(key, "値は1つだけ指定してください");
        }
        String elapsed = params.getFirst("elapsedMs");
        if (elapsed == null || !elapsed.matches("[1-9][0-9]{0,7}") || Long.parseLong(elapsed) > 86400000) {
            errors.put("elapsedMs", "計測時間が不正です");
        }
        if (errors.isEmpty()) {
            try {
                switch (records.register(form)) {
                    case SAVED -> {
                        registrations.finish(requestId, State.SAVED);
                        return status(requestId);
                    }
                    case MISSING_CERTIFICATION -> errors.put("certificationId", "対象資格が削除されています");
                    case INVALID_MATERIAL -> errors.put("materialId", "教材を選び直すか、指定を解除してください。");
                    case FUTURE_DATE -> errors.put("studyDate", "学習日は日本時間の今日以前の日付を入力してください");
                }
            } catch (RuntimeException ex) {
                registrations.finish(requestId, State.UNKNOWN);
                throw ex;
            }
        }
        registrations.finish(requestId, State.REJECTED);
        return Map.of("state", "REJECTED", "errors", errors);
    }
}

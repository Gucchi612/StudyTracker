package com.studytracker.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.studytracker.entity.ExamResult;
import com.studytracker.entity.LearningStatus;
import com.studytracker.form.CertificationForm;
import com.studytracker.service.CertificationService;
import jakarta.validation.Validator;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CertificationController {
    private final CertificationService service;
    private final Validator validator;

    public CertificationController(CertificationService service, Validator validator) {
        this.service = service;
        this.validator = validator;
    }

    @GetMapping("/")
    String home() {
        return "redirect:/certifications";
    }

    @GetMapping("/certifications")
    String list(Model model) {
        model.addAttribute("items", service.list());
        return "certifications/list";
    }

    @GetMapping("/certifications/new")
    String create(Model model) {
        return showForm(model, new CertificationForm("", "", "",
                LearningStatus.NOT_STARTED.name(), ExamResult.NOT_TAKEN.name()), Map.of());
    }

    @PostMapping("/certifications")
    String register(@RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        var form = new CertificationForm(params.getFirst("name"), params.getFirst("examDate"),
                params.getFirst("targetMinutes"), params.getFirst("status"), params.getFirst("result"));
        var errors = new HashMap<String, String>();
        validator.validate(form).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        form.checkSelectionsAndDate(errors);
        for (String field : List.of("name", "examDate", "targetMinutes", "status", "result")) {
            if (params.getOrDefault(field, List.of()).size() > 1) {
                errors.put(field, "値は1つだけ指定してください");
            }
        }
        if (!errors.isEmpty()) {
            return showForm(model, form, errors);
        }
        long id = service.register(form);
        redirect.addFlashAttribute("success", "資格を登録しました");
        return "redirect:/certifications/" + id;
    }

    private String showForm(Model model, CertificationForm form, Map<String, String> errors) {
        model.addAttribute("form", form);
        model.addAttribute("issues", errors);
        model.addAttribute("statuses", LearningStatus.values());
        model.addAttribute("results", ExamResult.values());
        return "certifications/form";
    }

    @GetMapping("/certifications/{id}")
    String detail(@PathVariable String id, Model model, RedirectAttributes redirect) {
        if (id.matches("[0-9]{1,19}")) {
            try {
                long key = Long.parseLong(id);
                var item = service.find(key);
                if (item.isPresent()) {
                    model.addAttribute("item", item.get());
                    return "certifications/detail";
                }
            } catch (NumberFormatException ex) {
                // BIGINTの範囲外も不存在と同じ案内にする。
            }
        }
        redirect.addFlashAttribute("notice", "資格が見つかりません");
        return "redirect:/certifications";
    }
}

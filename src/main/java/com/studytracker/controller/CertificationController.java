package com.studytracker.controller;

import java.net.URI;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.studytracker.dto.CalendarQuery;
import com.studytracker.entity.ExamResult;
import com.studytracker.entity.LearningStatus;
import com.studytracker.form.CertificationForm;
import com.studytracker.service.CertificationIconService.Change;
import com.studytracker.service.CertificationIconService;
import com.studytracker.service.CertificationService;
import jakarta.validation.Validator;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class CertificationController {
    private final com.studytracker.service.LearningMaterialService materials;
    private final CertificationService service;
    private final Validator validator;
    private final CertificationIconService images;
    private final DeleteConfirmations confirmations;

    public CertificationController(CertificationService service, Validator validator,
                                   DeleteConfirmations confirmations, CertificationIconService images,
                                   com.studytracker.service.LearningMaterialService materials) {
        this.materials = materials;
        this.images = images;
        this.confirmations = confirmations;
        this.service = service;
        this.validator = validator;
    }

    @GetMapping("/")
    String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    String dashboard(@RequestParam MultiValueMap<String, String> params, Model model) {
        var page = service.dashboard(CalendarQuery.from(params));
        model.addAttribute("dashboard", page.dashboard());
        model.addAttribute("calendar", page.calendar());
        return "dashboard";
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
    String register(@RequestParam(required = false) List<MultipartFile> icon,
                    @RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        var form = readForm(params);
        var errors = validate(form, params);
        var change = imageChange(icon, params, errors);
        if (!errors.isEmpty()) {
            return showForm(model, form, errors);
        }
        long id = service.register(form, change);
        redirect.addFlashAttribute("success", "資格を登録しました");
        return "redirect:/certifications/" + id;
    }

    @GetMapping("/certifications/{id}/edit")
    String edit(@PathVariable String id, Model model, RedirectAttributes redirect) {
        Long key = parseId(id);
        if (key == null) {
            return missing(redirect);
        }
        var form = service.editForm(key);
        if (form.isEmpty()) {
            return missing(redirect);
        }
        model.addAttribute("editId", key);
        return showForm(model, form.get(), Map.of());
    }

    @PostMapping("/certifications/{id}/edit")
    String update(@RequestParam(required = false) List<MultipartFile> icon, @PathVariable String id,
                  @RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        Long key = parseId(id);
        if (key == null) {
            return missing(redirect);
        }
        var form = readForm(params);
        var errors = validate(form, params);
        var change = imageChange(icon, params, errors);
        if (!errors.isEmpty()) {
            if (service.find(key).isEmpty()) {
                return missing(redirect);
            }
            model.addAttribute("editId", key);
            return showForm(model, form, errors);
        }
        if (!service.update(key, form, change)) {
            return missing(redirect);
        }
        redirect.addFlashAttribute("success", "資格を更新しました");
        return "redirect:/certifications/" + key;
    }

    @GetMapping("/certifications/{id}/icon")
    ResponseEntity<byte[]> icon(@PathVariable long id) {
        var image = service.icon(id);
        if (image.isPresent()) {
            return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noCache())
                    .body(image.get());
        }
        if (!service.exists(id)) return ResponseEntity.notFound().build();
        return ResponseEntity.status(302).cacheControl(CacheControl.noCache())
                .location(URI.create("/images/default-certification.png")).build();
    }

    private Change imageChange(List<MultipartFile> files, MultiValueMap<String, String> params,
                               Map<String, String> errors) {
        try {
            if (files != null && files.size() > 1) throw new IllegalArgumentException("画像は1枚だけ選択してください。");
            var removal = params.get("removeIcon");
            if (removal != null && !removal.equals(List.of("true"))) {
                throw new IllegalArgumentException("削除の指定が正しくありません。");
            }
            return images.prepare(files == null || files.isEmpty() ? null : files.getFirst(), removal != null);
        } catch (IllegalArgumentException ex) {
            errors.put("icon", ex.getMessage());
            return null;
        }
    }

    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    @ExceptionHandler(DataAccessException.class)
    String databaseError(Model model) {
        model.addAttribute("notice", "データを処理できませんでした。保存結果を確認して再度お試しください。");
        return "error";
    }

    private CertificationForm readForm(MultiValueMap<String, String> params) {
        return new CertificationForm(params.getFirst("name"), params.getFirst("examDate"),
                params.getFirst("targetMinutes"), params.getFirst("status"), params.getFirst("result"));
    }

    private Map<String, String> validate(CertificationForm form, MultiValueMap<String, String> params) {
        var errors = new HashMap<String, String>();
        validator.validate(form).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        form.checkSelectionsAndDate(errors);
        for (String field : List.of("name", "examDate", "targetMinutes", "status", "result")) {
            if (params.getOrDefault(field, List.of()).size() > 1) {
                errors.put(field, "値は1つだけ指定してください");
            }
        }
        return errors;
    }

    private String showForm(Model model, CertificationForm form, Map<String, String> errors) {
        if (model.getAttribute("editId") instanceof Long id) {
            service.find(id).ifPresent(item -> model.addAttribute("editing", item));
        }
        model.addAttribute("form", form);
        model.addAttribute("issues", errors);
        model.addAttribute("statuses", LearningStatus.values());
        model.addAttribute("results", ExamResult.values());
        return "certifications/form";
    }

    @GetMapping("/certifications/{id}")
    String detail(@PathVariable String id, Model model, RedirectAttributes redirect) {
        Long key = parseId(id);
        if (key == null) {
            return missing(redirect);
        }
        var detail = service.detail(key);
        if (detail.isEmpty()) {
            return missing(redirect);
        }
        model.addAttribute("materials", materials.recent(key));
        model.addAttribute("detail", detail.get());
        model.addAttribute("item", detail.get().item());
        model.addAttribute("deleteToken", confirmations.issue(
                DeleteConfirmations.Kind.CERTIFICATION, key, detail.get().item().updatedAt()));
        return "certifications/detail";
    }

    @PostMapping("/certifications/{id}/delete")
    String delete(@PathVariable String id, @RequestParam MultiValueMap<String, String> params,
                  RedirectAttributes redirect) {
        Long key = parseId(id);
        if (key == null) {
            return missing(redirect);
        }
        Instant confirmedAt = confirmations.consume(DeleteConfirmations.Kind.CERTIFICATION,
                key, params.get("confirmation"));
        CertificationService.Deletion result;
        try {
            result = service.delete(key, confirmedAt);
        } catch (CertificationService.ReferencedCertificationException ex) {
            result = CertificationService.Deletion.HAS_RECORDS;
        }
        switch (result) {
            case DELETED -> {
                redirect.addFlashAttribute("success", "資格を削除しました");
                return "redirect:/certifications";
            }
            case MISSING -> { return missing(redirect); }
            case HAS_MATERIALS -> redirect.addFlashAttribute("notice", "教材があるため削除できません");
            case HAS_RECORDS -> redirect.addFlashAttribute("notice", "学習記録があるため削除できません");
            case UNCONFIRMED -> redirect.addFlashAttribute("notice", "削除の確認が必要です");
        }
        return "redirect:/certifications/" + key;
    }

    private Long parseId(String id) {
        if (!id.matches("[0-9]{1,19}")) {
            return null;
        }
        try {
            long key = Long.parseLong(id);
            return key > 0 ? key : null;
        } catch (NumberFormatException ex) {
            // BIGINTの範囲外も不存在と同じ案内にする。
            return null;
        }
    }

    private String missing(RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", "資格が見つかりません");
        return "redirect:/certifications";
    }
}

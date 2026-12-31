package com.studytracker.controller;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.studytracker.dto.CertificationView;
import com.studytracker.entity.StudyCategory;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.service.CertificationService;
import com.studytracker.service.StudyRecordService;
import jakarta.validation.Validator;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class StudyRecordController {
    private final StudyRecordService records;
    private final CertificationService certifications;
    private final Validator validator;

    public StudyRecordController(StudyRecordService records, CertificationService certifications, Validator validator) {
        this.records = records;
        this.certifications = certifications;
        this.validator = validator;
    }

    @GetMapping("/study-records")
    String list(@RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        var options = certifications.list();
        Long id = StudyRecordForm.parseId(params.getFirst("certificationId"));
        if (invalidFilter(params, options, id)) {
            return missing(redirect);
        }
        int page = pageNumber(params, "page");
        if (page == 0) {
            model.addAttribute("notice", "ページ番号は正の整数で指定してください。先頭ページを表示します。");
        }
        model.addAttribute("options", options);
        model.addAttribute("filterId", id);
        model.addAttribute("records", records.list(id, Math.max(1, page)));
        return "study-records/list";
    }

    private boolean invalidFilter(MultiValueMap<String, String> params, List<CertificationView> options, Long id) {
        return params.containsKey("certificationId") && (params.get("certificationId").size() != 1
                || id == null || options.stream().noneMatch(item -> item.id() == id));
    }

    private int pageNumber(MultiValueMap<String, String> params, String key) {
        if (!params.containsKey(key)) {
            return 1;
        }
        String raw = params.getFirst(key);
        if (params.get(key).size() != 1 || raw == null || !raw.matches("[0-9]+")) {
            return 0;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return Integer.MAX_VALUE;
        }
    }

    @GetMapping("/study-records/new")
    String create(@RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        var options = certifications.list();
        Long id = StudyRecordForm.parseId(params.getFirst("certificationId"));
        if (invalidFilter(params, options, id)) {
            return missing(redirect);
        }
        var form = new StudyRecordForm(id == null ? "" : id.toString(), records.today().toString(), "", "", "");
        return showForm(model, options, form, Map.of(), params, id);
    }

    @PostMapping("/study-records")
    String register(@RequestParam MultiValueMap<String, String> params, Model model, RedirectAttributes redirect) {
        var form = new StudyRecordForm(params.getFirst("certificationId"), params.getFirst("studyDate"),
                params.getFirst("durationMinutes"), params.getFirst("memo"), params.getFirst("category"));
        var errors = new HashMap<String, String>();
        validator.validate(form).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        form.checkFields(errors);
        for (String field : List.of("certificationId", "studyDate", "durationMinutes", "memo", "category")) {
            if (params.getOrDefault(field, List.of()).size() > 1) {
                errors.put(field, "値は1つだけ指定してください");
            }
        }
        if (errors.isEmpty()) {
            switch (records.register(form)) {
                case SAVED -> {
                    redirect.addFlashAttribute("success", "学習記録を登録しました");
                    return "redirect:/study-records?certificationId=" + Long.parseLong(form.certificationId());
                }
                case MISSING_CERTIFICATION -> { return missing(redirect); }
                case FUTURE_DATE -> errors.put("studyDate", "学習日は日本時間の今日以前の日付を入力してください");
            }
        }
        var options = certifications.list();
        if (!errors.containsKey("certificationId")
                && invalidFilter(params, options, StudyRecordForm.parseId(form.certificationId()))) {
            return missing(redirect);
        }
        return showForm(model, options, form, errors, params, StudyRecordForm.parseId(params.getFirst("originId")));
    }

    private String showForm(Model model, List<CertificationView> options, StudyRecordForm form,
                            Map<String, String> errors, MultiValueMap<String, String> params, Long originId) {
        // 取消先に任意URLを渡さず、初期選択と最終登録先を分ける。
        String from = params.getFirst("from");
        boolean detail = "detail".equals(from) && originId != null;
        boolean list = "list".equals(from);
        model.addAttribute("from", detail ? "detail" : "list");
        model.addAttribute("originId", detail || list ? originId : null);
        model.addAttribute("page", list ? Math.max(1, pageNumber(params, "page")) : 1);
        model.addAttribute("options", options);
        model.addAttribute("categories", StudyCategory.values());
        model.addAttribute("form", form);
        model.addAttribute("issues", errors);
        return "study-records/form";
    }

    private String missing(RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", "指定した資格が見つかりません");
        return "redirect:/certifications";
    }
}

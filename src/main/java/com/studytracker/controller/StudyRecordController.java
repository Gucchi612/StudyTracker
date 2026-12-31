package com.studytracker.controller;

import java.time.Instant;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class StudyRecordController {
    private final StudyRecordService records;
    private final CertificationService certifications;
    private final Validator validator;
    private final DeleteConfirmations confirmations;

    public StudyRecordController(StudyRecordService records, CertificationService certifications,
                                 Validator validator, DeleteConfirmations confirmations) {
        this.records = records;
        this.certifications = certifications;
        this.validator = validator;
        this.confirmations = confirmations;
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
        var result = records.list(id, Math.max(1, page));
        var tokens = new HashMap<Long, String>();
        result.forEach(item -> tokens.put(item.id(), confirmations.issue(
                DeleteConfirmations.Kind.STUDY_RECORD, item.id(), item.updatedAt())));
        model.addAttribute("deleteTokens", tokens);
        model.addAttribute("records", result);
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
        var form = readForm(params, params.getFirst("certificationId"));
        var errors = validate(form, params);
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

    private StudyRecordForm readForm(MultiValueMap<String, String> params, String ownerId) {
        return new StudyRecordForm(ownerId, params.getFirst("studyDate"), params.getFirst("durationMinutes"),
                params.getFirst("memo"), params.getFirst("category"));
    }

    private Map<String, String> validate(StudyRecordForm form, MultiValueMap<String, String> params) {
        var errors = new HashMap<String, String>();
        validator.validate(form).forEach(v -> errors.put(v.getPropertyPath().toString(), v.getMessage()));
        form.checkFields(errors);
        for (String field : List.of("certificationId", "studyDate", "durationMinutes", "memo", "category")) {
            if (params.getOrDefault(field, List.of()).size() > 1) {
                errors.put(field, "値は1つだけ指定してください");
            }
        }
        return errors;
    }

    @GetMapping("/study-records/{id}/edit")
    String edit(@PathVariable String id, @RequestParam MultiValueMap<String, String> params,
                Model model, RedirectAttributes redirect) {
        Long key = StudyRecordForm.parseId(id);
        var data = key == null ? null : records.editData(key).orElse(null);
        if (data == null) {
            return recordMissing(params, redirect);
        }
        return showEdit(model, key, data.owner(), data.form(), Map.of(), params);
    }

    @PostMapping("/study-records/{id}/edit")
    String update(@PathVariable String id, @RequestParam MultiValueMap<String, String> params,
                  Model model, RedirectAttributes redirect) {
        // 値を変換する前にキーの存在を判定する。空・同一ID・複数指定も拒否する。
        boolean ownerSpecified = params.keySet().stream().anyMatch(name ->
                name.equals("certificationId") || name.startsWith("certificationId[")
                        || name.equals("certification.id") || name.equals("certification_id"));
        Long key = StudyRecordForm.parseId(id);
        var data = key == null ? null : records.editData(key).orElse(null);
        if (data == null) {
            return recordMissing(params, redirect);
        }
        if (ownerSpecified) {
            return showEdit(model, key, data.owner(), data.form(), Map.of("certificationId",
                    "編集時に対象資格は指定できません。資格を変更する場合は削除後に再登録してください"), params);
        }
        var form = readForm(params, data.form().certificationId());
        var errors = validate(form, params);
        if (errors.isEmpty()) {
            switch (records.update(key, form)) {
                case SAVED -> {
                    redirect.addFlashAttribute("success", "学習記録を更新しました");
                    return backToList(params, redirect);
                }
                case MISSING -> { return recordMissing(params, redirect); }
                case FUTURE_DATE -> errors.put("studyDate", "学習日は日本時間の今日以前の日付を入力してください");
            }
        }
        return showEdit(model, key, data.owner(), form, errors, params);
    }

    private String showEdit(Model model, long id, CertificationView owner, StudyRecordForm form,
                            Map<String, String> errors, MultiValueMap<String, String> params) {
        model.addAttribute("editId", id);
        model.addAttribute("owner", owner);
        model.addAttribute("filterId", StudyRecordForm.parseId(params.getFirst("filterId")));
        model.addAttribute("page", Math.max(1, pageNumber(params, "page")));
        model.addAttribute("categories", StudyCategory.values());
        model.addAttribute("form", form);
        model.addAttribute("issues", errors);
        return "study-records/form";
    }

    @PostMapping("/study-records/{id}/delete")
    String delete(@PathVariable String id, @RequestParam MultiValueMap<String, String> params,
                  RedirectAttributes redirect) {
        Long key = StudyRecordForm.parseId(id);
        if (key == null) {
            return recordMissing(params, redirect);
        }
        Instant confirmedAt = confirmations.consume(DeleteConfirmations.Kind.STUDY_RECORD,
                key, params.get("confirmation"));
        switch (records.delete(key, confirmedAt)) {
            case MISSING -> { return recordMissing(params, redirect); }
            case UNCONFIRMED -> redirect.addFlashAttribute("notice", "削除の確認が必要です");
            case DELETED -> redirect.addFlashAttribute("success", "学習記録を削除しました");
        }
        return backToList(params, redirect);
    }

    private String recordMissing(MultiValueMap<String, String> params, RedirectAttributes redirect) {
        redirect.addFlashAttribute("notice", "学習記録が見つかりません");
        return backToList(params, redirect);
    }

    private String backToList(MultiValueMap<String, String> params, RedirectAttributes redirect) {
        Long filter = StudyRecordForm.parseId(params.getFirst("filterId"));
        if (filter != null) {
            redirect.addAttribute("certificationId", filter);
        }
        redirect.addAttribute("page", Math.max(1, pageNumber(params, "page")));
        return "redirect:/study-records";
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

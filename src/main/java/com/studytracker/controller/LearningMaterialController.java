package com.studytracker.controller;

import java.util.List;
import com.studytracker.entity.LearningStatus;
import com.studytracker.entity.MaterialType;
import com.studytracker.form.LearningMaterialForm;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.repository.MaterialQueries;
import com.studytracker.service.CertificationService;
import com.studytracker.service.LearningMaterialService;
import jakarta.validation.Validator;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/materials")
public class LearningMaterialController {
    private final LearningMaterialService service;
    private final CertificationService certifications;
    private final DeleteConfirmations confirmations;
    private final Validator validator;

    public LearningMaterialController(LearningMaterialService service, CertificationService certifications,
                                      DeleteConfirmations confirmations, Validator validator) {
        this.service = service;
        this.certifications = certifications;
        this.confirmations = confirmations;
        this.validator = validator;
    }

    private static long id(String raw) {
        Long value = StudyRecordForm.parseId(raw);
        if (value == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return value;
    }

    private static int page(String raw) {
        if (raw == null) return 1;
        long value = id(raw);
        if (value > Integer.MAX_VALUE / 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return (int)value;
    }

    private void choices(Model model) {
        model.addAttribute("materialPage",true);
        var owners = certifications.list();
        model.addAttribute("owners",owners);
        var labels = new java.util.HashMap<Long,String>();
        owners.forEach(c -> labels.put(c.id(),c.label()));
        model.addAttribute("labels",labels);
        model.addAttribute("types",MaterialType.values());
        model.addAttribute("statuses",LearningStatus.values());
    }

    @GetMapping
    String list(@RequestParam MultiValueMap<String,String> params, Model model) {
        if (params.values().stream().anyMatch(v -> v.size()!=1)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String cert = params.getFirst("certificationId");
        Long owner = cert == null || cert.isEmpty() ? null : id(cert);
        String type = params.getOrDefault("type",List.of("")).getFirst();
        String status = params.getOrDefault("status",List.of("")).getFirst();
        String q = params.getOrDefault("q",List.of("")).getFirst().strip();
        if (q.codePointCount(0,q.length())>100 || q.indexOf(0)>=0 || owner!=null && !certifications.exists(owner))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            if (!type.isEmpty()) MaterialType.valueOf(type);
            if (!status.isEmpty()) LearningStatus.valueOf(status);
        } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST); }
        choices(model);
        var filter = new MaterialQueries.Filter(owner,type,status,q,null);
        model.addAttribute("filter",filter);
        model.addAttribute("result",service.list(filter,page(params.getFirst("page"))));
        return "materials/list";
    }

    @GetMapping("/options")
    @ResponseBody
    ResponseEntity<List<MaterialQueries.Option>> options(@RequestParam List<String> certificationId) {
        if (certificationId.size()!=1) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        long owner = id(certificationId.getFirst());
        if (!certifications.exists(owner)) return ResponseEntity.notFound().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.options(owner));
    }

    @GetMapping("/{key}/image")
    ResponseEntity<byte[]> image(@PathVariable long key) {
        return service.image(key).map(data -> ResponseEntity.ok().cacheControl(CacheControl.noCache())
                .contentType(MediaType.IMAGE_PNG).body(data)).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{key}")
    String detail(@PathVariable String key, @RequestParam(required=false) String page, Model model) {
        var item = service.get(id(key));
        model.addAttribute("materialPage",true);
        model.addAttribute("item",item);
        model.addAttribute("owner",certifications.find(item.certificationId()).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        model.addAttribute("history",service.history(item.id(),page(page)));
        if (item.count()==0) model.addAttribute("deleteToken",confirmations.issue(
                DeleteConfirmations.Kind.MATERIAL,item.id(),item.updatedAt()));
        return "materials/detail";
    }

    @GetMapping("/new")
    String create(@RequestParam(required=false) String certificationId, Model model) {
        if (certificationId!=null && !certifications.exists(id(certificationId)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        choices(model);
        model.addAttribute("form",new LearningMaterialForm(certificationId,null,null,"NOT_STARTED",null,null,null,"keep",null));
        return "materials/form";
    }

    @GetMapping("/{key}/edit")
    String edit(@PathVariable String key, Model model) {
        var item = service.get(id(key));
        choices(model);
        model.addAttribute("item",item);
        model.addAttribute("form",new LearningMaterialForm(""+item.certificationId(),item.name(),item.type().name(),
                item.status().name(),item.materialUrl(),item.author(),item.memo(),"keep",null));
        return "materials/form";
    }

    @PostMapping({"","/{key}/edit"})
    String save(@PathVariable(required=false) String key, @RequestParam MultiValueMap<String,String> p,
                @RequestParam(required=false) List<MultipartFile> image, Model model) {
        Long target = key == null ? null : id(key);
        var form = new LearningMaterialForm(p.getFirst("certificationId"),p.getFirst("name"),p.getFirst("materialType"),
                p.getFirst("status"),p.getFirst("materialUrl"),p.getFirst("author"),p.getFirst("memo"),
                p.getFirst("operation"),p.getFirst("imageUrl"));
        try {
            if (p.values().stream().anyMatch(v -> v.size()!=1) || image!=null && image.size()!=1)
                throw new IllegalArgumentException("値は1つだけ指定してください。");
            if (!validator.validate(form).isEmpty())
                throw new IllegalArgumentException("教材名は必須です。文字数の上限と使用できない文字を確認してください。");
            return "redirect:/materials/"+service.save(target,form,image==null ? null : image.getFirst());
        } catch (IllegalArgumentException e) {
            choices(model);
            if (target!=null) model.addAttribute("item",service.get(target));
            model.addAttribute("form",form);
            model.addAttribute("notice",e.getMessage());
            return "materials/form";
        }
    }

    @PostMapping("/{key}/delete")
    String delete(@PathVariable String key, @RequestParam MultiValueMap<String,String> params, RedirectAttributes redirect) {
        long target = id(key);
        try {
            service.delete(target,confirmations.consume(DeleteConfirmations.Kind.MATERIAL,target,params.get("confirmation")));
            redirect.addFlashAttribute("success","教材を削除しました。");
        } catch (IllegalArgumentException e) {
            redirect.addFlashAttribute("notice",e.getMessage());
        }
        return "redirect:/materials";
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    String missing(Model model) {
        model.addAttribute("notice","教材が見つかりません。");
        return "error";
    }

    @ExceptionHandler(DataAccessException.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    String failed(Model model) {
        model.addAttribute("notice","教材を処理できませんでした。一覧で保存結果を確認してください。");
        return "error";
    }
}

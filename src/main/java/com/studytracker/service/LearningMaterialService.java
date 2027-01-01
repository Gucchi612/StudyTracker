package com.studytracker.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.studytracker.dto.LearningMaterialView;
import com.studytracker.entity.*;
import com.studytracker.form.LearningMaterialForm;
import com.studytracker.repository.*;
import com.studytracker.repository.MaterialQueries.Filter;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
public class LearningMaterialService {
    private final LearningMaterialRepository materials;
    private final CertificationRepository certifications;
    private final LearningMaterialImageRepository images;
    private final MaterialQueries queries;
    private final StudyRecordRepository records;
    private final Clock clock;

    public LearningMaterialService(LearningMaterialRepository materials, CertificationRepository certifications,
            LearningMaterialImageRepository images, MaterialQueries queries, StudyRecordRepository records, Clock clock) {
        this.materials = materials;
        this.certifications = certifications;
        this.images = images;
        this.queries = queries;
        this.records = records;
        this.clock = clock;
    }

    public List<MaterialQueries.Option> options(long owner) { return queries.options(owner); }
    public Optional<byte[]> image(long id) { return images.find(id); }
    public List<LearningMaterialView> recent(long owner) {
        return queries.list(new Filter(owner,"","","",null),5,0);
    }
    public Page<LearningMaterialView> list(Filter f, int page) {
        long count = queries.count(f);
        var request = PageRequest.of((int)Math.min(page-1,Math.max(0,(count-1)/50)),50);
        return new PageImpl<>(queries.list(f,50,request.getOffset()),request,count);
    }
    public Page<com.studytracker.dto.StudyRecordView> history(long id, int page) {
        return records.findByMaterialIdOrderByStudyDateDescIdDesc(id, PageRequest.of(page-1,50))
                .map(com.studytracker.dto.StudyRecordView::from);
    }

    public LearningMaterialView get(long id) {
        return queries.list(new Filter(null,"","","",id),1,0).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("教材が見つかりません。"));
    }

    @Transactional
    public long save(Long id, LearningMaterialForm form, MultipartFile file) {
        form.check();
        boolean upload = file != null && !(file.isEmpty() && "".equals(file.getOriginalFilename()));
        if (upload != form.operation().equals("file") || id == null && form.operation().equals("remove"))
            throw new IllegalArgumentException("画像の操作とファイルの指定を確認してください。");
        byte[] png = upload ? new ImageProcessor().prepare(file,640,1048576) : null;
        long owner = Long.parseLong(form.certificationId());
        if (certifications.findOneById(owner).isEmpty()) throw new IllegalArgumentException("資格が見つかりません。");
        var item = id == null ? new LearningMaterial(owner) : materials.findOneById(id)
                .orElseThrow(() -> new IllegalArgumentException("教材が見つかりません。"));
        if (item.getCertificationId() != owner) throw new IllegalArgumentException("所属資格は変更できません。");
        item.update(form.name(),MaterialType.valueOf(form.materialType()),LearningStatus.valueOf(form.status()),
                form.materialUrl(),form.author(),form.memo());
        if (id == null) materials.saveAndFlush(item);
        if (!form.operation().equals("keep") && images.change(item.getId(),png,form.imageUrl()) && id != null)
            item.markImageChanged(clock.instant());
        return item.getId();
    }

    @Transactional
    public void delete(long id, Instant confirmed) {
        var item = materials.findOneById(id).orElseThrow(() -> new IllegalArgumentException("教材が見つかりません。"));
        if (!item.getUpdatedAt().equals(confirmed)) throw new IllegalArgumentException("削除をもう一度確認してください。");
        if (records.existsByMaterialId(id)) throw new IllegalArgumentException("学習記録があるため削除できません。");
        materials.delete(item);
        materials.flush();
    }
}

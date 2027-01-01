package com.studytracker.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.time.ZoneId;

import com.studytracker.dto.CertificationView;
import com.studytracker.dto.StudyRecordView;
import com.studytracker.entity.LearningMaterial;
import com.studytracker.repository.LearningMaterialRepository;
import com.studytracker.entity.StudyCategory;
import com.studytracker.entity.StudyRecord;
import com.studytracker.form.StudyRecordForm;
import com.studytracker.repository.CertificationRepository;
import com.studytracker.repository.StudyRecordRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyRecordService {
    private static final int PAGE_SIZE = 50;
    private static final Sort ORDER = Sort.by(Sort.Direction.DESC, "studyDate", "id");
    private static final ZoneId JST = ZoneId.of("Asia/Tokyo");

    private final StudyRecordRepository records;
    private final CertificationRepository certifications;

    private final LearningMaterialRepository materials;

    public StudyRecordService(StudyRecordRepository records, CertificationRepository certifications,
                              LearningMaterialRepository materials) {
        this.materials = materials;
        this.records = records;
        this.certifications = certifications;
    }

    public LocalDate today() {
        return LocalDate.now(JST);
    }

    public enum Registration { SAVED, INVALID_MATERIAL, FUTURE_DATE, MISSING_CERTIFICATION }

    @Transactional
    public Registration register(StudyRecordForm form) {
        // 最終選択の資格だけをロックし、存在確認後の親削除を防ぐ。
        var target = certifications.findOneById(Long.parseLong(form.certificationId()));
        if (target.isEmpty()) {
            return Registration.MISSING_CERTIFICATION;
        }
        LocalDate date = form.date();
        if (date.isAfter(today())) {
            return Registration.FUTURE_DATE;
        }
        var material = material(form, target.get().getId());
        if (specified(form) && material == null) return Registration.INVALID_MATERIAL;
        var record = new StudyRecord(target.get(), date, Integer.parseInt(form.durationMinutes()),
                form.memo(), StudyCategory.valueOf(form.category()));
        record.setMaterial(material);
        records.save(record);
        return Registration.SAVED;
    }

    private boolean specified(StudyRecordForm form) {
        return form.materialId() != null && !form.materialId().isEmpty();
    }

    private LearningMaterial material(StudyRecordForm form, long owner) {
        Long id = StudyRecordForm.parseId(form.materialId());
        return id == null ? null : materials.findOneById(id)
                .filter(m -> m.getCertificationId() == owner).orElse(null);
    }

    public record EditData(CertificationView owner, StudyRecordForm form) {}

    @Transactional(readOnly = true)
    public Optional<EditData> editData(long id) {
        return records.findById(id).map(record -> {
            var owner = CertificationView.from(record.getCertification());
            var form = new StudyRecordForm(Long.toString(owner.id()), record.getStudyDate().toString(),
                    Integer.toString(record.getDurationMinutes()), record.getMemo(), record.getCategory().name(),
                    record.getMaterial() == null ? null : record.getMaterial().getId().toString());
            return new EditData(owner, form);
        });
    }

    public enum Update { SAVED, INVALID_MATERIAL, FUTURE_DATE, MISSING }

    @Transactional
    public Update update(long id, StudyRecordForm form) {
        var target = records.findOneById(id);
        if (target.isEmpty()) {
            return Update.MISSING;
        }
        LocalDate date = form.date();
        if (date.isAfter(today())) {
            return Update.FUTURE_DATE;
        }
        // 旧画面等で項目自体がない場合と、明示的な未指定を区別する。
        if (form.materialId() != null) {
            var material = material(form, target.get().getCertification().getId());
            if (specified(form) && material == null) return Update.INVALID_MATERIAL;
            target.get().setMaterial(material);
        }
        target.get().update(date, Integer.parseInt(form.durationMinutes()), form.memo(),
                StudyCategory.valueOf(form.category()));
        return Update.SAVED;
    }

    public enum Deletion { DELETED, MISSING, UNCONFIRMED }

    @Transactional
    public Deletion delete(long id, Instant confirmedAt) {
        var target = records.findOneById(id);
        if (target.isEmpty()) {
            return Deletion.MISSING;
        }
        // 一覧表示後に訂正された記録は、最新内容の再確認が必要。
        if (!target.get().getUpdatedAt().equals(confirmedAt)) {
            return Deletion.UNCONFIRMED;
        }
        records.delete(target.get());
        return Deletion.DELETED;
    }

    @Transactional(readOnly = true)
    public Page<StudyRecordView> list(Long certificationId, int page) {
        // JPAのオフセット上限を超える要求でも最終ページへ補正する。
        int index = Math.min(page - 1, Integer.MAX_VALUE / PAGE_SIZE);
        var result = fetch(certificationId, index);
        if (index > 0 && result.isEmpty()) {
            result = fetch(certificationId, Math.max(0, result.getTotalPages() - 1));
        }
        return result.map(StudyRecordView::from);
    }

    private Page<StudyRecord> fetch(Long certificationId, int index) {
        var request = PageRequest.of(index, PAGE_SIZE, ORDER);
        return certificationId == null ? records.findAllBy(request)
                : records.findByCertificationId(certificationId, request);
    }
}

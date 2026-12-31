package com.studytracker.service;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.studytracker.dto.CertificationView;
import com.studytracker.entity.Certification;
import com.studytracker.form.CertificationForm;
import com.studytracker.repository.CertificationRepository;
import com.studytracker.repository.StudyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CertificationService {
    private final CertificationRepository repository;
    private final StudyRecordRepository records;

    public CertificationService(CertificationRepository repository, StudyRecordRepository records) {
        this.records = records;
        this.repository = repository;
    }

    @Transactional
    public long register(CertificationForm form) {
        var certification = new Certification(form.name(), form.date(), Integer.parseInt(form.targetMinutes()),
                form.learningStatus(), form.examResult());
        return repository.save(certification).getId();
    }

    public Optional<CertificationForm> editForm(long id) {
        return repository.findById(id).map(item -> new CertificationForm(item.getName(),
                item.getExamDate() == null ? "" : item.getExamDate().toString().replace("+", ""),
                Integer.toString(item.getTargetMinutes()), item.getStatus().name(), item.getResult().name()));
    }

    @Transactional
    public boolean update(long id, CertificationForm form) {
        var item = repository.findOneById(id);
        if (item.isEmpty()) {
            return false;
        }
        // 管理中のEntityの変更検知に任せ、同値なら監査日時も更新しない。
        item.get().update(form.name(), form.date(), Integer.parseInt(form.targetMinutes()),
                form.learningStatus(), form.examResult());
        return true;
    }

    public enum Deletion { DELETED, MISSING, UNCONFIRMED, HAS_RECORDS }

    public static class ReferencedCertificationException extends RuntimeException {
        ReferencedCertificationException(Throwable cause) {
            super("学習記録があるため削除できません", cause);
        }
    }

    @Transactional
    public Deletion delete(long id, Instant confirmedAt) {
        // 記録登録と同じ順序で親をロックし、待機後の状態で削除可否を判定する。
        var target = repository.findOneById(id);
        if (target.isEmpty()) {
            return Deletion.MISSING;
        }
        if (!target.get().getUpdatedAt().equals(confirmedAt)) {
            return Deletion.UNCONFIRMED;
        }
        if (records.existsByCertificationId(id)) {
            return Deletion.HAS_RECORDS;
        }
        try {
            repository.delete(target.get());
            repository.flush();
        } catch (DataIntegrityViolationException ex) {
            // 外部キー違反だけを利用者向けに変換し、例外のままトランザクションを抜ける。
            if (ex.getMostSpecificCause() instanceof SQLException sql && "23503".equals(sql.getSQLState())) {
                throw new ReferencedCertificationException(ex);
            }
            throw ex;
        }
        return Deletion.DELETED;
    }

    public List<CertificationView> list() {
        return repository.findAll(Sort.by("id")).stream().map(CertificationView::from).toList();
    }

    public Optional<CertificationView> find(long id) {
        return repository.findById(id).map(CertificationView::from);
    }
}

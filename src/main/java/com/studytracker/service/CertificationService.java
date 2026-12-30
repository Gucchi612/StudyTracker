package com.studytracker.service;

import java.util.List;
import java.util.Optional;

import com.studytracker.dto.CertificationView;
import com.studytracker.entity.Certification;
import com.studytracker.form.CertificationForm;
import com.studytracker.repository.CertificationRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CertificationService {
    private final CertificationRepository repository;

    public CertificationService(CertificationRepository repository) {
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

    public List<CertificationView> list() {
        return repository.findAll(Sort.by("id")).stream().map(CertificationView::from).toList();
    }

    public Optional<CertificationView> find(long id) {
        return repository.findById(id).map(CertificationView::from);
    }
}

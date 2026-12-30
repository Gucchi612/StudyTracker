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

    public List<CertificationView> list() {
        return repository.findAll(Sort.by("id")).stream().map(CertificationView::from).toList();
    }

    public Optional<CertificationView> find(long id) {
        return repository.findById(id).map(CertificationView::from);
    }
}

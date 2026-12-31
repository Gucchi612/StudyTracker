package com.studytracker.repository;

import com.studytracker.entity.StudyRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyRecordRepository extends JpaRepository<StudyRecord, Long> {
    @EntityGraph(attributePaths = "certification")
    Page<StudyRecord> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = "certification")
    Page<StudyRecord> findByCertificationId(long certificationId, Pageable pageable);
}

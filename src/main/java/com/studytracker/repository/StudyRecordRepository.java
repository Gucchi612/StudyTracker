package com.studytracker.repository;

import java.util.Optional;

import com.studytracker.entity.StudyRecord;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyRecordRepository extends JpaRepository<StudyRecord, Long> {
    boolean existsByCertificationId(long certificationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StudyRecord> findOneById(long id);

    @EntityGraph(attributePaths = "certification")
    Page<StudyRecord> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = "certification")
    Page<StudyRecord> findByCertificationId(long certificationId, Pageable pageable);
}

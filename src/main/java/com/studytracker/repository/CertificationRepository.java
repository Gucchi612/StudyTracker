package com.studytracker.repository;

import java.util.Optional;

import com.studytracker.entity.Certification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface CertificationRepository extends JpaRepository<Certification, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Certification> findOneById(long id);
}

package com.studytracker.repository;

import java.util.Optional;

import com.studytracker.entity.Certification;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface CertificationRepository extends JpaRepository<Certification, Long> {
    @org.springframework.data.jpa.repository.Query(value="select exists(select 1 from study.learning_materials where certification_id=:id)", nativeQuery=true)
    boolean hasMaterials(long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Certification> findOneById(long id);
}

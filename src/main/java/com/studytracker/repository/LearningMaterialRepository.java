package com.studytracker.repository;

import java.util.Optional;
import com.studytracker.entity.LearningMaterial;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

public interface LearningMaterialRepository extends JpaRepository<LearningMaterial, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<LearningMaterial> findOneById(long id);
}

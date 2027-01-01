package com.studytracker.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.studytracker.dto.StudyTotals;
import com.studytracker.entity.StudyRecord;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface StudyRecordRepository extends JpaRepository<StudyRecord, Long> {
    String SUMS = """
            coalesce(sum(duration_minutes), 0),
                   coalesce(sum(duration_minutes) filter (where study_date between :monday and :sunday), 0),
                   coalesce(sum(duration_minutes) filter (where study_date between :firstDay and :lastDay), 0)
            from study.study_records
            """;

    String TOTALS = "select " + SUMS;

    record GroupedTotals(long certificationId, long total, long week, long month) {}

    @Query(value = "select certification_id, " + SUMS + " group by certification_id", nativeQuery = true)
    List<GroupedTotals> totalsByCertification(LocalDate monday, LocalDate sunday, LocalDate firstDay, LocalDate lastDay);

    @Query(value = TOTALS + " where certification_id = :id", nativeQuery = true)
    StudyTotals totalsFor(long id, LocalDate monday, LocalDate sunday, LocalDate firstDay, LocalDate lastDay);

    @Query(value = TOTALS, nativeQuery = true)
    StudyTotals totalsForAll(LocalDate monday, LocalDate sunday, LocalDate firstDay, LocalDate lastDay);

    boolean existsByMaterialId(long materialId);

    @EntityGraph(attributePaths = {"certification", "material"})
    Page<StudyRecord> findByMaterialIdOrderByStudyDateDescIdDesc(long materialId, Pageable pageable);

    boolean existsByCertificationId(long certificationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<StudyRecord> findOneById(long id);

    @EntityGraph(attributePaths = {"certification", "material"})
    Page<StudyRecord> findAllBy(Pageable pageable);

    @EntityGraph(attributePaths = {"certification", "material"})
    Page<StudyRecord> findByCertificationId(long certificationId, Pageable pageable);

    record DailyTotal(LocalDate date, long minutes, long count) {}

    String DAILY = """
            select study_date, sum(duration_minutes), count(*)
            from study.study_records where study_date between :start and :end
            """;

    @Query(value = DAILY + " group by study_date", nativeQuery = true)
    List<DailyTotal> daily(LocalDate start, LocalDate end);

    @Query(value = DAILY + " and certification_id = :id group by study_date", nativeQuery = true)
    List<DailyTotal> dailyFor(LocalDate start, LocalDate end, long id);

    @Query("select r from StudyRecord r join fetch r.certification left join fetch r.material where r.studyDate = :date order by r.id desc")
    List<StudyRecord> onDate(LocalDate date, Pageable pageable);

    @Query("""
            select r from StudyRecord r join fetch r.certification left join fetch r.material
            where r.studyDate = :date and r.certification.id = :id order by r.id desc
            """)
    List<StudyRecord> onDateFor(LocalDate date, long id, Pageable pageable);
}

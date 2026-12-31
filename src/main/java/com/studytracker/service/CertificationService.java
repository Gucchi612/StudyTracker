package com.studytracker.service;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;

import com.studytracker.dto.CertificationView;
import com.studytracker.dto.StudyTotals;
import com.studytracker.entity.Certification;
import com.studytracker.entity.ExamResult;
import com.studytracker.form.CertificationForm;
import com.studytracker.repository.CertificationRepository;
import com.studytracker.repository.StudyRecordRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CertificationService {
    private final CertificationRepository repository;
    private final StudyRecordRepository records;
    private final Clock clock;

    public CertificationService(CertificationRepository repository, StudyRecordRepository records, Clock clock) {
        this.clock = clock.withZone(ZoneId.of("Asia/Tokyo"));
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

    public record Detail(CertificationView item, StudyTotals totals, BigInteger percentage, String examInfo,
                         boolean awaitingExam) {}

    // 目標時間と実績を同じスナップショットから取得する。
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Detail> detail(long id) {
        LocalDate today = LocalDate.now(clock);
        return repository.findById(id).map(item -> {
            StudyTotals totals = totals(id, today);
            return new Detail(CertificationView.from(item), totals,
                    percentage(totals.total(), item.getTargetMinutes()),
                    examInfo(item.getResult(), item.getExamDate(), today), item.getResult() == ExamResult.NOT_TAKEN);
        });
    }

    public StudyTotals overallTotals() {
        return totals(null, LocalDate.now(clock));
    }

    private StudyTotals totals(Long id, LocalDate today) {
        LocalDate monday = today.with(DayOfWeek.MONDAY);
        LocalDate sunday = monday.plusDays(6);
        LocalDate first = today.withDayOfMonth(1);
        LocalDate last = today.with(TemporalAdjusters.lastDayOfMonth());
        return id == null ? records.totalsForAll(monday, sunday, first, last)
                : records.totalsFor(id, monday, sunday, first, last);
    }

    static BigInteger percentage(long minutes, int target) {
        return BigDecimal.valueOf(minutes).movePointRight(2)
                .divide(BigDecimal.valueOf(target), 0, RoundingMode.HALF_UP).toBigIntegerExact();
    }

    static String examInfo(ExamResult result, LocalDate date, LocalDate today) {
        if (result != ExamResult.NOT_TAKEN) return result.getLabel();
        if (date == null) return "未設定";
        if (date.isBefore(today)) return "試験予定日経過";
        if (date.equals(today)) return "試験当日";
        return "残り" + ChronoUnit.DAYS.between(today, date) + "日";
    }

    public List<CertificationView> list() {
        return repository.findAll(Sort.by("id")).stream().map(CertificationView::from).toList();
    }

    public Optional<CertificationView> find(long id) {
        return repository.findById(id).map(CertificationView::from);
    }
}

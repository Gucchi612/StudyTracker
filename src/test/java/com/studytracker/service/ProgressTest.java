package com.studytracker.service;

import java.math.BigInteger;
import java.time.LocalDate;

import com.studytracker.entity.ExamResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProgressTest {
    @ParameterizedTest
    @CsvSource({"0,1000,0", "994,1000,99", "995,1000,100", "999,1000,100", "1000,1000,100",
            "1004,1000,100", "1005,1000,101", "1200,1000,120", "60,90,67", "1499,10001,15", "49749,50000,99",
            "9223372036854775807,1,922337203685477580700"})
    void roundsOnce(long minutes, int target, BigInteger expected) {
        assertEquals(expected, CertificationService.percentage(minutes, target));
    }

    @ParameterizedTest
    @CsvSource({"NOT_TAKEN,,未設定", "NOT_TAKEN,2024-02-28,試験予定日経過", "NOT_TAKEN,2024-02-29,試験当日",
            "NOT_TAKEN,2024-03-01,残り1日", "PASSED,,合格", "FAILED,,不合格",
            "PASSED,2024-03-01,合格", "FAILED,2024-02-29,不合格", "PASSED,2024-02-28,合格"})
    void examPriority(ExamResult result, LocalDate date, String expected) {
        assertEquals(expected, CertificationService.examInfo(result, date, LocalDate.of(2024, 2, 29)));
    }
}

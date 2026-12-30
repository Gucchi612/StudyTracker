package com.studytracker.dto;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CertificationViewTest {
    @ParameterizedTest
    @CsvSource({"0,0分", "30,30分", "60,1時間", "90,1時間30分", "150,2時間30分", "1500,25時間", "60000,1000時間"})
    void formatsMinutes(int minutes, String expected) {
        assertEquals(expected, CertificationView.formatMinutes(minutes));
    }
}

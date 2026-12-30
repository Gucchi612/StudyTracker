package com.studytracker.form;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CertificationFormTest {
    @Test
    void retainsInternalSpacesAndOtherUnicodeCharacters() {
        String name = "\u00a0Ａ  a　\t資格📘\u00a0";
        var form = new CertificationForm("　\t " + name + " \t　", "", "1", "NOT_STARTED", "NOT_TAKEN");
        assertEquals(name, form.name());
    }
}

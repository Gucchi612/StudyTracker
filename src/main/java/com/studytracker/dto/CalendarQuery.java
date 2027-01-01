package com.studytracker.dto;

import org.springframework.util.MultiValueMap;

public record CalendarQuery(String month, String certificationId, String date, String detailPage) {
    public static CalendarQuery from(MultiValueMap<String, String> params) {
        return new CalendarQuery(single(params, "month"), allOrId(params),
                single(params, "date"), single(params, "detailPage"));
    }

    private static String allOrId(MultiValueMap<String, String> params) {
        var values = params.get("certificationId");
        return values != null && values.size() == 1 && values.getFirst().isEmpty()
                ? null : single(params, "certificationId");
    }

    private static String single(MultiValueMap<String, String> params, String key) {
        var values = params.get(key);
        // 省略と重複指定を区別し、重複は形式不正として扱う。
        return values == null ? null : values.size() == 1 ? values.getFirst() : "";
    }
}

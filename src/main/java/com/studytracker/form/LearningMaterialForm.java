package com.studytracker.form;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import com.studytracker.entity.LearningStatus;
import com.studytracker.entity.MaterialType;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import org.hibernate.validator.constraints.CodePointLength;

public record LearningMaterialForm(String certificationId,
        @NotEmpty @CodePointLength(max=100) @Pattern(regexp="[^\\p{Cntrl}]+") String name,
        String materialType, String status, @CodePointLength(max=2048) String materialUrl,
        @CodePointLength(max=100) @Pattern(regexp="[^\\p{Cntrl}]+") String author,
        @CodePointLength(max=1000) @Pattern(regexp="[^\\x00]*") String memo,
        String operation, @CodePointLength(max=2048) String imageUrl) {
    public LearningMaterialForm {
        name = trim(name);
        author = trim(author);
        materialUrl = trim(materialUrl);
        imageUrl = trim(imageUrl);
        memo = memo == null || memo.isEmpty() ? null : memo.replace("\r\n","\n").replace('\r','\n');
    }

    private static String trim(String value) {
        if (value == null) return null;
        int from = 0, to = value.length();
        while (from < to && " 　\t".indexOf(value.charAt(from)) >= 0) from++;
        while (to > from && " 　\t".indexOf(value.charAt(to - 1)) >= 0) to--;
        return from == to ? null : value.substring(from, to);
    }

    public String textareaMemo() {
        // textarea直後の改行をブラウザが読み飛ばす分を補う。
        return memo != null && memo.startsWith("\n") ? "\n" + memo : memo;
    }

    public void check() {
        if (StudyRecordForm.parseId(certificationId) == null)
            throw new IllegalArgumentException("資格を選択してください。");
        try {
            MaterialType.valueOf(materialType);
            LearningStatus.valueOf(status);
        } catch (NullPointerException | IllegalArgumentException e) {
            throw new IllegalArgumentException("教材種別と学習ステータスを選択してください。");
        }
        if (!safeUrl(materialUrl) || !safeUrl(imageUrl))
            throw new IllegalArgumentException("URLには公開サイトのHTTPSアドレスを入力してください。");
        if (operation == null || !Set.of("keep","file","url","remove").contains(operation)
                || operation.equals("url") != (imageUrl != null))
            throw new IllegalArgumentException("画像の操作と入力内容を確認してください。");
    }

    public static boolean safeUrl(String value) {
        if (value == null) return true;
        try {
            var uri = URI.create(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null
                    || uri.getHost() == null || uri.getPort() > 65535 || uri.getPort() == 0) return false;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            // 数値・短縮表記のIPやローカル名を取り込まない。DNS解決は行わない。
            return host.matches(".+\\.[a-z][a-z0-9-]*") && !host.matches(".*\\.(localhost|local|internal|lan|home|0x[0-9a-f]+)")
                    && !host.endsWith(".home.arpa") && !value.matches("(?i).*%(00|0a|0d).*");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}

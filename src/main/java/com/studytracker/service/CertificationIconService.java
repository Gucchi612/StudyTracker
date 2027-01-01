package com.studytracker.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class CertificationIconService {
    public record Change(byte[] png, boolean remove) {}

    public Change prepare(MultipartFile file, boolean remove) {
        if (file == null || (file.isEmpty() && "".equals(file.getOriginalFilename()))) {
            return new Change(null, remove);
        }
        if (remove) throw new IllegalArgumentException("画像の変更と削除は同時に指定できません。");
        return new Change(new ImageProcessor().prepare(file, 256, 512 * 1024), false);
    }
}

package com.studytracker.service;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Locale;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class CertificationIconService {
    private static final String INVALID = "画像を読み込めません。破損していないJPEGまたはPNGを選択してください。";

    public record Change(byte[] png, boolean remove) {}

    public Change prepare(MultipartFile file, boolean remove) {
        if (file == null || (file.isEmpty() && "".equals(file.getOriginalFilename()))) {
            return new Change(null, remove);
        }
        if (remove) throw new IllegalArgumentException("画像の変更と削除は同時に指定できません。");
        if (file.isEmpty()) throw new IllegalArgumentException("空の画像は登録できません。");
        if (file.getSize() > 2 * 1024 * 1024) throw new IllegalArgumentException("画像は2MiB以内にしてください。");
        String name = file.getOriginalFilename();
        if (name == null || name.matches("(?s).*[\\\\/:\\p{Cntrl}].*") || name.contains("..")) {
            throw new IllegalArgumentException("ファイル名を変更して選択してください。");
        }
        String extension = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        String format = switch (extension) {
            case "png" -> "png";
            case "jpeg", "jpg" -> "jpeg";
            default -> throw new IllegalArgumentException("JPEGまたはPNGを選択してください。");
        };
        if (name.lastIndexOf('.') <= 0) throw new IllegalArgumentException(INVALID);
        try {
            return new Change(normalize(file.getBytes(), format), false);
        } catch (ResolutionException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new IllegalArgumentException(INVALID, ex);
        }
    }

    private static class ResolutionException extends IllegalArgumentException {
        ResolutionException() {
            super("画像の解像度は各辺4096px、合計1600万画素以内にしてください。");
        }
    }

    private byte[] normalize(byte[] data, String format) throws IOException {
        if (format.equals("png")) {
            checkChunks(data);
        } else if (data.length < 4 || data[data.length - 2] != (byte) 0xff || data[data.length - 1] != (byte) 0xd9) {
            throw new IOException();
        }
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var reader = ImageIO.getImageReadersByFormatName(format).next();
            try {
                reader.setInput(input, true, true);
                reader.addIIOReadWarningListener((source, warning) -> { throw new IllegalArgumentException(INVALID); });
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096 || (long) width * height > 16_000_000) {
                    throw new ResolutionException();
                }
                return resize(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    // ImageIOで読み飛ばされるチャンクも破損を検出し、末尾への追記を拒否する。
    private void checkChunks(byte[] data) throws IOException {
        var buffer = ByteBuffer.wrap(data);
        if (buffer.getLong() != 0x89504e470d0a1a0aL) throw new IOException();
        while (buffer.remaining() >= 12) {
            int size = buffer.getInt();
            if (size < 0 || size > buffer.remaining() - 8) throw new IOException();
            var crc = new CRC32();
            crc.update(data, buffer.position(), size + 4);
            int type = buffer.getInt();
            buffer.position(buffer.position() + size);
            if (buffer.getInt() != (int) crc.getValue()) throw new IOException();
            if (type == 0x49454e44) {
                if (size != 0 || buffer.hasRemaining()) throw new IOException();
                return;
            }
        }
        throw new IOException();
    }

    private byte[] resize(BufferedImage source) throws IOException {
        double scale = Math.min(1.0, 256.0 / Math.max(source.getWidth(), source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", output) || output.size() > 512 * 1024) throw new IOException();
        return output.toByteArray();
    }
}

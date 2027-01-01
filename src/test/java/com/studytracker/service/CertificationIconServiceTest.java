package com.studytracker.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;

class CertificationIconServiceTest {
    private final CertificationIconService service = new CertificationIconService();

    private MockMultipartFile file(String name, byte[] data) {
        return new MockMultipartFile("icon", name, "image/png", data);
    }

    private byte[] image(int width, int height, String type) throws Exception {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY), type, output);
        return output.toByteArray();
    }

    @ParameterizedTest
    @CsvSource({"4095,1,true", "4096,1,true", "4097,1,false", "1,4096,true", "1,4097,false",
            "3999,4000,true", "4000,4000,true", "4001,4000,false", "1,1,true", "257,257,true"})
    void dimensions(int w, int h, boolean allowed) throws Exception {
        var upload = file("a.PNG", image(w, h, "png"));
        if (!allowed) {
            assertThrows(IllegalArgumentException.class, () -> service.prepare(upload, false));
            return;
        }
        byte[] png = service.prepare(upload, false).png();
        assertTrue(png.length <= 524288);
        var decoded = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(Math.min(256, Math.max(w, h)), Math.max(decoded.getWidth(), decoded.getHeight()));
    }

    @Test
    void invalidImagesAndNames() throws Exception {
        var bytes = image(20, 40, "png");
        for (String name : new String[]{"a.jpg", "a.webp", "a.svg", "../a.png", "a\\x.png", "a.exe", "a\n.png"}) {
            assertThrows(IllegalArgumentException.class, () -> service.prepare(file(name, bytes), false));
        }
        assertThrows(IllegalArgumentException.class, () -> service.prepare(file("a.png", bytes), true));
        assertThrows(IllegalArgumentException.class, () -> service.prepare(file("a.png", new byte[0]), false));
        bytes[20] ^= 1;
        assertThrows(IllegalArgumentException.class, () -> service.prepare(file("a.png", bytes), false));
    }

    @Test
    void byteLimitAndJpegConversion() throws Exception {
        byte[] jpeg = image(600, 300, "jpeg");
        for (int size : new int[]{2097151, 2097152, 2097153}) {
            // JPEGのコメント領域で有効な画像のまま正確なサイズに調整する。
            var bytes = new ByteArrayOutputStream();
            var output = new java.io.DataOutputStream(bytes);
            output.write(jpeg, 0, 2);
            int remaining = size - jpeg.length;
            while (remaining > 0) {
                int length = Math.min(remaining, 60000);
                output.writeShort(0xfffe);
                output.writeShort(length - 2);
                output.write(new byte[length - 4]);
                remaining -= length;
            }
            output.write(jpeg, 2, jpeg.length - 2);
            var upload = file("logo.jpg", bytes.toByteArray());
            if (size > 2097152) {
                assertThrows(IllegalArgumentException.class, () -> service.prepare(upload, false));
            } else {
                byte[] png = service.prepare(upload, false).png();
                assertEquals((byte) 0x89, png[0]);
                assertEquals(128, ImageIO.read(new ByteArrayInputStream(png)).getHeight());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"1280,640,png,640,320","640,1280,jpg,320,640","100,75,png,100,75"})
    void materialCover(int width,int height,String type,int expectedWidth,int expectedHeight) throws Exception {
        var upload = file("book."+type, image(width,height,type));
        byte[] png = new ImageProcessor().prepare(upload,640,1048576);
        assertTrue(png.length <= 1048576);
        var result = ImageIO.read(new ByteArrayInputStream(png));
        assertEquals(expectedWidth,result.getWidth());
        assertEquals(expectedHeight,result.getHeight());
    }

    @Test
    void materialFurtherReduction() throws Exception {
        var image = new BufferedImage(640,640,BufferedImage.TYPE_INT_ARGB);
        var random = new java.util.Random(42);
        for (int i=0; i<640; i++) for (int j=0; j<640; j++) image.setRGB(i,j,random.nextInt());
        var out = new ByteArrayOutputStream();
        ImageIO.write(image,"png",out);
        assertTrue(out.size()>1048576 && out.size()<=2097152);
        var saved = new ImageProcessor().prepare(file("book.png",out.toByteArray()),640,1048576);
        assertTrue(saved.length<=1048576);
        assertTrue(ImageIO.read(new ByteArrayInputStream(saved)).getWidth()<640);
    }
}

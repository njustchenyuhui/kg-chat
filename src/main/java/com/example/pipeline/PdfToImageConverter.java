package com.example.pipeline;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Component
public class PdfToImageConverter {

    /**
     * 将 PDF 或图片输入流转换为 Base64 编码的图片列表
     * @param inputStream 文件输入流
     * @param fileName 文件名（用于判断类型）
     * @return Base64 图片列表（不含 data: 前缀）
     */
    public List<String> convertToBase64(InputStream inputStream, String fileName) throws Exception {
        String lower = fileName.toLowerCase();

        if (lower.endsWith(".pdf")) {
            return convertPdf(inputStream);
        } else if (lower.matches(".*\\.(png|jpg|jpeg|gif|bmp|webp)$")) {
            return java.util.Collections.singletonList(readImageToBase64(inputStream));
        } else {
            throw new IllegalArgumentException("不支持的文件格式: " + fileName);
        }
    }

    private List<String> convertPdf(InputStream inputStream) throws Exception {
        List<String> images = new ArrayList<>();
        byte[] pdfBytes = readAllBytes(inputStream);
        try (PDDocument document = Loader.loadPDF(pdfBytes)) {
            PDFRenderer renderer = new PDFRenderer(document);
            for (int i = 0; i < document.getNumberOfPages(); i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, 200);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                ImageIO.write(image, "png", baos);
                images.add(Base64.getEncoder().encodeToString(baos.toByteArray()));
            }
        }
        return images;
    }

    private String readImageToBase64(InputStream inputStream) throws Exception {
        byte[] bytes = readAllBytes(inputStream);
        return Base64.getEncoder().encodeToString(bytes);
    }

    /** 兼容 JDK 8：读取输入流全部字节（JDK 9+ 才有 readAllBytes） */
    private byte[] readAllBytes(InputStream inputStream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = inputStream.read(buffer)) != -1) {
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }
}

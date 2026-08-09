package com.example.pipeline;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 从 PDF / Word / txt 中提取文字。
 * 扫描版 PDF（无文字层）返回空白，由上层回退为图片视觉解析。
 */
@Component
public class DocumentTextExtractor {

    /** 提取文字；返回 null 表示文件类型不支持文字提取 */
    public String extractText(InputStream in, String fileName) throws Exception {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".pdf")) return extractPdf(in);
        if (lower.endsWith(".docx")) return extractDocx(in);
        if (lower.endsWith(".doc")) return extractDoc(in);
        if (lower.endsWith(".txt")) return readText(in);
        return null;
    }

    private String extractPdf(InputStream in) throws Exception {
        byte[] bytes = readAllBytes(in);
        try (PDDocument doc = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            return stripper.getText(doc);
        }
    }

    private String extractDocx(InputStream in) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(in)) {
            try (XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
                return extractor.getText();
            }
        }
    }

    private String extractDoc(InputStream in) throws Exception {
        try (HWPFDocument doc = new HWPFDocument(in)) {
            try (WordExtractor extractor = new WordExtractor(doc)) {
                return extractor.getText();
            }
        }
    }

    private String readText(InputStream in) throws IOException {
        return new String(readAllBytes(in), StandardCharsets.UTF_8);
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

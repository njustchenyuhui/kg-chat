package com.example.pipeline;

import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/**
 * 把 .xls/.xlsx 的单元格内容转成紧凑文本（格式无关），
 * 供 LLM 按 prompt 规范做语义抽取。
 */
@Component
public class ExcelTextDumper {

    private static final DataFormatter FMT = new DataFormatter(Locale.ROOT);

    /** 读取第一个 sheet，输出 "R{n}: C1=值 | C2=值 | ..."（仅非空单元格） */
    public String dump(byte[] bytes, String filename) throws Exception {
        String lower = filename == null ? "" : filename.toLowerCase();
        if (lower.endsWith(".xlsx")) {
            try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                return dumpSheet(wb.getSheetAt(0));
            }
        }
        try (HSSFWorkbook wb = new HSSFWorkbook(new ByteArrayInputStream(bytes))) {
            return dumpSheet(wb.getSheetAt(0));
        }
    }

    private String dumpSheet(Sheet sheet) {
        StringBuilder sb = new StringBuilder();
        for (Row row : sheet) {
            if (row == null) continue;
            StringBuilder line = new StringBuilder("R").append(row.getRowNum() + 1).append(": ");
            boolean any = false;
            for (Cell cell : row) {
                if (cell == null) continue;
                String v = FMT.formatCellValue(cell).trim();
                if (!v.isEmpty()) {
                    line.append(colLetter(cell.getColumnIndex())).append('=').append(v.replace('\n', ' ')).append(" | ");
                    any = true;
                }
            }
            if (any) sb.append(line).append('\n');
        }
        return sb.toString();
    }

    private String colLetter(int i) {
        StringBuilder sb = new StringBuilder();
        i++;
        while (i > 0) {
            int m = (i - 1) % 26;
            sb.insert(0, (char) ('A' + m));
            i = (i - 1) / 26;
        }
        return sb.toString();
    }
}

package com.example.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 加载可编辑的 prompt / flow 规范文件。
 * 优先从文件系统加载（默认 doc/prompt 目录，改文件即生效、无需重新编译），
 * 文件不存在时回退到 classpath:/prompt/。
 */
@Service
public class PromptService {

    private final String promptDir;

    public PromptService(@Value("${import.prompt-dir:doc/prompt}") String promptDir) {
        this.promptDir = promptDir;
    }

    /** 按文件名加载规范内容（如 药敏报告解析_prompt.md） */
    public String load(String name) throws IOException {
        // 1. 文件系统：cwd/promptDir/name
        Path p = Paths.get(promptDir, name);
        if (Files.exists(p)) {
            return new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        }
        // 2. classpath:/prompt/name
        try (InputStream in = getClass().getResourceAsStream("/prompt/" + name)) {
            if (in != null) {
                return new String(readAllBytes(in), StandardCharsets.UTF_8);
            }
        }
        throw new IOException("找不到 prompt 文件: " + name + "（请检查 " + promptDir + " 目录）");
    }

    /** 按文件加载指定分区（===PROMPT_START:<id>=== ... ===PROMPT_END:<id>===） */
    public String loadSection(String name, String sectionId) throws IOException {
        String content = load(name);
        String start = "===PROMPT_START:" + sectionId + "===";
        String end = "===PROMPT_END:" + sectionId + "===";
        int s = content.indexOf(start);
        if (s < 0) throw new IOException("未找到提示词分区: " + sectionId + "（" + name + "）");
        int e = content.indexOf(end, s);
        if (e < 0) throw new IOException("提示词分区未闭合: " + sectionId + "（" + name + "）");
        return content.substring(s + start.length(), e).trim();
    }

    private byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}

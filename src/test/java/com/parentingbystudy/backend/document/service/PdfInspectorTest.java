package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// PDF 검사 테스트 (DOC-API-012)
class PdfInspectorTest {

    private final PdfInspector inspector = new PdfInspector();

    @Test
    @DisplayName("텍스트가 있는 PDF는 쪽수 반환")
    void returnsPageCount() throws Exception {
        assertThat(inspector.inspect(file(pdf("cell", "energy")))).isEqualTo(2);
    }

    @Test
    @DisplayName("마지막 쪽에만 한 글자가 있어도 통과")
    void acceptsPartialText() throws Exception {
        assertThat(inspector.inspect(file(pdf(null, null, "a")))).isEqualTo(3);
    }

    @Test
    @DisplayName("열람 암호가 있으면 FILE_PASSWORD_PROTECTED")
    void rejectsUserPassword() throws Exception {
        expectError(file(protectedPdf("user")), ErrorCode.FILE_PASSWORD_PROTECTED);
    }

    @Test
    @DisplayName("편집만 제한되고 열람 암호가 없으면 통과")
    void acceptsOwnerPasswordOnly() throws Exception {
        assertThat(inspector.inspect(file(protectedPdf("")))).isEqualTo(1);
    }

    @Test
    @DisplayName("PDF가 아닌 내용, 절반이 잘린 파일은 FILE_INVALID")
    void rejectsDamagedFile() throws Exception {
        byte[] content = pdf("cell");

        expectError(file("글".getBytes(StandardCharsets.UTF_8)), ErrorCode.FILE_INVALID);
        expectError(file(Arrays.copyOf(content, content.length / 2)), ErrorCode.FILE_INVALID);
    }

    @Test
    @DisplayName("0쪽 PDF는 FILE_INVALID")
    void rejectsEmptyDocument() throws Exception {
        expectError(file(pdf()), ErrorCode.FILE_INVALID);
    }

    @Test
    @DisplayName("이미지만 있거나 공백만 있으면 FILE_TEXT_UNREADABLE")
    void rejectsPdfWithoutText() throws Exception {
        expectError(file(imagePdf()), ErrorCode.FILE_TEXT_UNREADABLE);
        expectError(file(pdf("   ")), ErrorCode.FILE_TEXT_UNREADABLE);
        expectError(file(pdf(null, null)), ErrorCode.FILE_TEXT_UNREADABLE);
    }

    @Test
    @DisplayName("업로드 파일을 읽지 못하면 INTERNAL_SERVER_ERROR")
    void separatesServerError() {
        MultipartFile broken = new MockMultipartFile("file", "a.pdf", "application/pdf", new byte[]{1}) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("임시 파일 읽기 실패");
            }
        };

        expectError(broken, ErrorCode.INTERNAL_SERVER_ERROR);
    }

    private void expectError(MultipartFile file, ErrorCode expected) {
        assertThatThrownBy(() -> inspector.inspect(file))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    private static MockMultipartFile file(byte[] content) {
        return new MockMultipartFile("file", "a.pdf", "application/pdf", content);
    }

    // 쪽마다 텍스트를 넣은 PDF (null은 빈 쪽)
    private static byte[] pdf(String... pages) throws IOException {
        try (PDDocument document = new PDDocument()) {
            for (String text : pages) {
                addPage(document, text);
            }
            return save(document);
        }
    }

    // 편집을 제한한 PDF (열람 암호가 빈 값이면 암호 없이 열림)
    private static byte[] protectedPdf(String userPassword) throws IOException {
        try (PDDocument document = new PDDocument()) {
            addPage(document, "cell");
            AccessPermission permission = new AccessPermission();
            permission.setCanModify(false);
            document.protect(new StandardProtectionPolicy("owner", userPassword, permission));
            return save(document);
        }
    }

    // 스캔본처럼 이미지만 있는 PDF
    private static byte[] imagePdf() throws IOException {
        try (PDDocument document = new PDDocument()) {
            PDPage page = new PDPage();
            document.addPage(page);
            BufferedImage image = new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawImage(LosslessFactory.createFromImage(document, image), 72, 600);
            }
            return save(document);
        }
    }

    private static void addPage(PDDocument document, String text) throws IOException {
        PDPage page = new PDPage();
        document.addPage(page);
        if (text == null) {
            return;
        }
        try (PDPageContentStream content = new PDPageContentStream(document, page)) {
            content.beginText();
            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            content.newLineAtOffset(72, 720);
            content.showText(text);
            content.endText();
        }
    }

    private static byte[] save(PDDocument document) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        document.save(out);
        return out.toByteArray();
    }
}

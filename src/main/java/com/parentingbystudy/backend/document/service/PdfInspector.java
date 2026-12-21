package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

// PDF 쪽수와 텍스트 유무를 확인하는 검사기
@Component
public class PdfInspector {

    // 쪽수를 반환한다. 읽을 수 없는 PDF는 422로 거절한다.
    public int inspect(MultipartFile file) {
        try (PDDocument document = Loader.loadPDF(file.getBytes())) {
            int pageCount = document.getNumberOfPages();

            if (pageCount < 1 || !hasText(document, pageCount)) {
                throw new BusinessException(ErrorCode.PDF_TEXT_UNREADABLE);
            }

            return pageCount;
        } catch (IOException e) {
            // 열람 암호·손상 파일
            throw new BusinessException(ErrorCode.PDF_TEXT_UNREADABLE);
        }
    }

    // 텍스트가 있는 쪽을 찾으면 바로 멈춘다.
    private boolean hasText(PDDocument document, int pageCount) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();

        for (int page = 1; page <= pageCount; page++) {
            stripper.setStartPage(page);
            stripper.setEndPage(page);

            if (!stripper.getText(document).isBlank()) {
                return true;
            }
        }
        return false;
    }
}

package com.parentingbystudy.backend.document.service;

import com.parentingbystudy.backend.global.error.BusinessException;
import com.parentingbystudy.backend.global.error.ErrorCode;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

// PDF 쪽수와 텍스트 유무를 확인하는 검사기
@Component
public class PdfInspector {

    // 쪽수 반환. 암호, 손상, 텍스트 없음 순서로 확인한다.
    public int inspect(MultipartFile file) {
        byte[] content = readContent(file);

        try (PDDocument document = Loader.loadPDF(content)) {
            int pageCount = document.getNumberOfPages();

            if (pageCount < 1) {
                throw new BusinessException(ErrorCode.FILE_INVALID);
            }
            if (!hasText(document, pageCount)) {
                throw new BusinessException(ErrorCode.FILE_TEXT_UNREADABLE);
            }

            return pageCount;
        } catch (InvalidPasswordException e) {
            // 열람 암호 필요 (IOException의 하위 예외라 먼저 처리)
            throw new BusinessException(ErrorCode.FILE_PASSWORD_PROTECTED);
        } catch (IOException e) {
            // 손상되었거나 PDF가 아닌 파일
            throw new BusinessException(ErrorCode.FILE_INVALID);
        }
    }

    // 업로드 파일 읽기 (실패 시 서버 오류)
    private byte[] readContent(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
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

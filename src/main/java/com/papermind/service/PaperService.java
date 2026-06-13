package com.papermind.service;

import com.papermind.vo.PaperDetailVO;
import com.papermind.vo.PaperPageVO;
import com.papermind.vo.PaperReferenceVO;
import com.papermind.vo.PaperSectionVO;
import com.papermind.vo.PaperUploadVO;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

public interface PaperService {

    PaperUploadVO uploadAndParse(MultipartFile file);

    PaperDetailVO getPaperDetail(Long paperId);

    List<PaperPageVO> listPaperPages(Long paperId);

    List<PaperSectionVO> listPaperSections(Long paperId);

    List<PaperReferenceVO> listPaperReferences(Long paperId);
}

package com.learnassist.service;

import com.learnassist.model.vo.DocumentVO;

import java.util.List;

/** 文档收藏。 */
public interface DocumentFavoriteService {

    /** 收藏。重复收藏视为成功，不报错 */
    void favorite(Long userId, Long documentId);

    /** 取消收藏。本来就没收藏也视为成功 */
    void unfavorite(Long userId, Long documentId);

    /** 我的收藏，按收藏时间倒序 */
    List<DocumentVO> favorites(Long userId);
}

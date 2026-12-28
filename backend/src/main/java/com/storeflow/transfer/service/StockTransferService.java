package com.storeflow.transfer.service;

import com.storeflow.common.exception.BusinessException;
import com.storeflow.common.exception.ErrorCode;
import com.storeflow.stock.mapper.StockMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class StockTransferService {

    private final StockMapper stockMapper;

    public void transfer(Long fromStoreId, Long toStoreId, Long productId, int quantity, Long userId) {
        // 읽기
        var fromStock = stockMapper.findStockForTransfer(fromStoreId, productId);
        var toStock = stockMapper.findStockForTransfer(toStoreId, productId);

        // 검사
        if (fromStock == null || toStock == null) {
            throw new IllegalStateException("재고 행이 없습니다.");
        }
        if (fromStock.getQuantity() < quantity) {
            throw new BusinessException(ErrorCode.INSUFFICIENT_STOCK);
        }

        // 계산
        int fromAfter = fromStock.getQuantity() - quantity;
        int toAfter = toStock.getQuantity() + quantity;

        // 저장
        stockMapper.updateQuantity(fromStock.getStockId(), fromAfter, userId);
        stockMapper.updateQuantity(toStock.getStockId(), toAfter, userId);
    }

}

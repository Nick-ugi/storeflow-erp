package com.storeflow.transfer.service;

import com.storeflow.common.exception.BusinessException;
import com.storeflow.common.exception.ErrorCode;
import com.storeflow.stock.domain.LockedStock;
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
        if (fromStoreId.equals(toStoreId)) {
            throw BusinessException.invalidField("toStoreId", "출발 매장과 도착 매장은 같을 수 없습니다.");
        }

        // 읽기: 데드락을 막기 위해 매장 ID가 작은 쪽부터 잠근다
        LockedStock fromStock;
        LockedStock toStock;
        if (fromStoreId < toStoreId) {
            fromStock = stockMapper.findStockForTransfer(fromStoreId, productId);
            toStock = stockMapper.findStockForTransfer(toStoreId, productId);
        } else {
            toStock = stockMapper.findStockForTransfer(toStoreId, productId);
            fromStock = stockMapper.findStockForTransfer(fromStoreId, productId);
        }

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

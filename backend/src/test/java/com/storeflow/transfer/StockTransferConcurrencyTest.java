package com.storeflow.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.storeflow.common.code.Role;
import com.storeflow.common.exception.BusinessException;
import com.storeflow.common.exception.ErrorCode;
import com.storeflow.support.RealTransactionTestSupport;
import com.storeflow.support.TestFixtures;
import com.storeflow.transfer.service.StockTransferService;
import java.util.List;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class StockTransferConcurrencyTest extends RealTransactionTestSupport {

    @Autowired
    private StockTransferService stockTransferService;

    private TestFixtures fx;
    private Long storeA;
    private Long storeB;
    private Long productId;
    private Long userId;

    @BeforeEach
    void setUp() {
        fx = fixtures();
        storeA = fx.insertStore("GN01", "강남점");
        storeB = fx.insertStore("HD01", "홍대점");
        productId = fx.insertProduct(fx.insertCategory("상의"), "P-0001", "반팔 티셔츠", 12000, 29000);
        userId = fx.insertUser("mgr01", "test1234", Role.MANAGER, storeA);
        fx.insertStock(storeA, productId, 10, 0);
        fx.insertStock(storeB, productId, 0, 0);
    }

    @Test
    @DisplayName("7개를 옮기면 출발 매장은 7개 줄고 도착 매장은 7개 늘어난다")
    void transferOnce() {
        stockTransferService.transfer(storeA, storeB, productId, 7, userId);

        assertThat(fx.stockQuantity(storeA, productId)).isEqualTo(3);
        assertThat(fx.stockQuantity(storeB, productId)).isEqualTo(7);
    }

    @RepeatedTest(10)
    @DisplayName("재고 10개에서 7개 이동 두 건이 동시에 들어오면 한 건만 성공한다")
    void onlyOneTransferSucceeds() throws Exception {
        Callable<Object> task = () -> {
            stockTransferService.transfer(storeA, storeB, productId, 7, userId);
            return "성공";
        };

        List<Object> results = runConcurrently(List.of(task, task));

        System.out.println("결과=" + results
                + ", A=" + fx.stockQuantity(storeA, productId)
                + ", B=" + fx.stockQuantity(storeB, productId));

        assertThat(results).filteredOn(r -> "성공".equals(r)).hasSize(1);
        assertThat(results).filteredOn(BusinessException.class::isInstance).singleElement()
                .extracting("errorCode").isEqualTo(ErrorCode.INSUFFICIENT_STOCK);
        assertThat(fx.stockQuantity(storeA, productId)).isEqualTo(3);
        assertThat(fx.stockQuantity(storeB, productId)).isEqualTo(7);
    }

    @RepeatedTest(10)
    @DisplayName("A→B와 B→A 이동이 동시에 들어와도 둘 다 성공한다")
    void oppositeTransfersBothSucceed() throws Exception {
        jdbcTemplate.update("UPDATE stocks SET quantity = 100");

        var results = runConcurrently(List.of(
                () -> {
                    stockTransferService.transfer(storeA, storeB, productId, 10, userId);
                    return "성공";
                },
                () -> {
                    stockTransferService.transfer(storeB, storeA, productId, 5, userId);
                    return "성공";
                }));

        assertThat(results).allMatch(r -> "성공".equals(r));
        assertThat(fx.stockQuantity(storeA, productId)).isEqualTo(95);
        assertThat(fx.stockQuantity(storeB, productId)).isEqualTo(105);
    }

    @Test
    @DisplayName("입고 저장이 실패하면 먼저 저장한 출고도 함께 취소된다")
    void rollbackWhenReceivingFails() {
        jdbcTemplate.update("UPDATE stocks SET quantity = ? WHERE store_id = ?", Integer.MAX_VALUE, storeB);

        assertThatThrownBy(() -> stockTransferService.transfer(storeA, storeB, productId, 7, userId))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(fx.stockQuantity(storeA, productId)).isEqualTo(10);
        assertThat(fx.stockQuantity(storeB, productId)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @DisplayName("출발 매장과 도착 매장이 같으면 거부하고 재고는 바뀌지 않는다")
    void rejectSameStore() {
        assertThatThrownBy(() -> stockTransferService.transfer(storeA, storeA, productId, 7, userId))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION_ERROR);

        assertThat(fx.stockQuantity(storeA, productId)).isEqualTo(10);
    }

}

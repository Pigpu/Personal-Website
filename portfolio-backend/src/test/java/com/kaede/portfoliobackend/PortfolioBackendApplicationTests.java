package com.kaede.portfoliobackend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {"cos.secret-id=", "cos.secret-key="})
class PortfolioBackendApplicationTests {

    @Test
    void contextLoads() {
    }

}

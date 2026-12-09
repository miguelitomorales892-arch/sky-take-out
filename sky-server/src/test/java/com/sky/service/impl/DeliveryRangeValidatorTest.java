package com.sky.service.impl;

import com.sky.exception.OrderBusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DeliveryRangeValidatorTest {

    private static final String DEMO_SHOP_ADDRESS = "北京市海淀区上地十街10号";
    private static final String DEMO_DELIVERY_ADDRESS = "北京市海淀区上地十街1号辉煌国际广场";

    private MockRestServiceServer server;
    private RestClient client;
    private MockEnvironment environment;
    private DeliveryRangeValidator validator;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.map.baidu.com");
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
        environment = new MockEnvironment();
        validator = new DeliveryRangeValidator("海淀区门店", "test-ak", client, environment);
    }

    @Test
    void acceptsTheExampleAddressWithoutAnAkOnLoopback() {
        environment.setActiveProfiles("dev", "mock-payment");
        environment.setProperty("server.address", "127.0.0.1");
        DeliveryRangeValidator localValidator = new DeliveryRangeValidator(DEMO_SHOP_ADDRESS, "", client, environment);

        assertThatCode(() -> localValidator.check(DEMO_DELIVERY_ADDRESS)).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void rejectsOtherAddressesInLocalDemoMode() {
        environment.setActiveProfiles("dev", "mock-payment");
        environment.setProperty("server.address", "127.0.0.1");
        DeliveryRangeValidator localValidator = new DeliveryRangeValidator(DEMO_SHOP_ADDRESS, "", client, environment);

        assertThatThrownBy(() -> localValidator.check("上海市黄浦区南京东路1号"))
                .isInstanceOf(OrderBusinessException.class)
                .hasMessageContaining("辉煌国际广场");
        server.verify();
    }

    @Test
    void requiresRealConfigurationWithoutTheLoopbackBinding() {
        environment.setActiveProfiles("dev", "mock-payment");
        environment.setProperty("server.address", "0.0.0.0");
        DeliveryRangeValidator exposedValidator = new DeliveryRangeValidator(DEMO_SHOP_ADDRESS, "", client, environment);

        assertThatThrownBy(() -> exposedValidator.check(DEMO_DELIVERY_ADDRESS))
                .isInstanceOf(OrderBusinessException.class)
                .hasMessage("配送范围校验未配置，请联系商家");
        server.verify();
    }

    @Test
    void acceptsExactlyFiveKilometres() {
        expectRoute("{\"status\":0,\"result\":{\"routes\":[{\"distance\":5000}]}}");

        assertThatCode(() -> validator.check("海淀区收货地址")).doesNotThrowAnyException();
        server.verify();
    }

    @Test
    void rejectsA5001MetreRoute() {
        expectRoute("{\"status\":0,\"result\":{\"routes\":[{\"distance\":5001}]}}");

        assertThatThrownBy(() -> validator.check("海淀区收货地址"))
                .isInstanceOf(OrderBusinessException.class)
                .hasMessage("超出配送范围");
        server.verify();
    }

    @Test
    void refusesToTreatAnEmptyRouteAsWithinRange() {
        expectRoute("{\"status\":0,\"result\":{\"routes\":[]}}");

        assertThatThrownBy(() -> validator.check("海淀区收货地址"))
                .isInstanceOf(OrderBusinessException.class)
                .hasMessage("配送路线规划失败");
        server.verify();
    }

    private void expectRoute(String routeResponse) {
        server.expect(request -> assertThat(request.getURI().getQuery()).contains("address=海淀区门店&"))
                .andRespond(withSuccess("""
                        {"status":0,"result":{"location":{"lat":39.9000004,"lng":116.3000004}}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(request -> assertThat(request.getURI().getQuery()).contains("address=海淀区收货地址&"))
                .andRespond(withSuccess("""
                        {"status":0,"result":{"location":{"lat":39.9100004,"lng":116.3100004}}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(request -> assertThat(request.getURI().getQuery()).contains(
                        "origin=39.900000,116.300000&", "destination=39.910000,116.310000&"))
                .andRespond(withSuccess(routeResponse, MediaType.APPLICATION_JSON));
    }
}

package com.sky.service.impl;

import com.sky.exception.OrderBusinessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;

/** 根据驾车距离校验配送范围，并支持本机联调的固定测试地址。 */
@Component
class DeliveryRangeValidator {

    private static final int MAX_DELIVERY_METRES = 5000;
    private static final String DEMO_SHOP_ADDRESS = "北京市海淀区上地十街10号";
    private static final String DEMO_DELIVERY_ADDRESS = "北京市海淀区上地十街1号辉煌国际广场";
    private static final String GEOCODING_PATH = "/geocoding/v3/?address={address}&output=json&ak={ak}";
    private static final String ROUTE_PATH =
            "/directionlite/v1/driving?origin={origin}&destination={destination}&steps_info=0&ak={ak}";

    private final String shopAddress;
    private final String ak;
    private final RestClient client;
    private final Environment environment;

    @Autowired
    DeliveryRangeValidator(@Value("${sky.shop.address}") String shopAddress,
                           @Value("${sky.baidu.ak}") String ak, Environment environment) {
        this(shopAddress, ak, createClient(), environment);
    }

    DeliveryRangeValidator(String shopAddress, String ak, RestClient client, Environment environment) {
        this.shopAddress = shopAddress;
        this.ak = ak;
        this.client = client;
        this.environment = environment;
    }

    void check(String address) {
        if (!StringUtils.hasText(address)) {
            throw new OrderBusinessException("收货地址解析失败");
        }
        // 本机模拟支付联调时，可以用固定的示例门店和收货地址跑通下单。配置地图 AK 后，使用实际驾车距离。
        if (!StringUtils.hasText(ak) && DEMO_SHOP_ADDRESS.equals(shopAddress)
                && environment.matchesProfiles("dev & mock-payment")
                && "127.0.0.1".equals(environment.getProperty("server.address"))) {
            if (!DEMO_DELIVERY_ADDRESS.equals(address.strip())) {
                throw new OrderBusinessException("本机模拟配送请使用测试地址：" + DEMO_DELIVERY_ADDRESS);
            }
            return;
        }
        if (!StringUtils.hasText(shopAddress) || !StringUtils.hasText(ak)) {
            throw new OrderBusinessException("配送范围校验未配置，请联系商家");
        }
        // 先把门店和收货地址分别转成经纬度，再请求驾车路线。使用道路里程可计入绕行距离。
        String origin = geocode(shopAddress, "店铺地址解析失败");
        String destination = geocode(address, "收货地址解析失败");
        String routeError = "配送路线规划失败";
        JsonNode result = requestResult(ROUTE_PATH, routeError, origin, destination, ak);
        JsonNode distance = result.path("routes").path(0).path("distance");
        int metres = distance.asInt(-1);
        // 服务异常或空路线无法证明地址可配送。距离为 5000 米时仍允许下单。
        if (!distance.isIntegralNumber() || !distance.canConvertToInt() || metres < 0) {
            throw new OrderBusinessException(routeError);
        }
        if (metres > MAX_DELIVERY_METRES) {
            throw new OrderBusinessException("超出配送范围");
        }
    }

    private String geocode(String address, String errorMessage) {
        JsonNode location = requestResult(GEOCODING_PATH, errorMessage, address, ak).path("location");
        JsonNode lat = location.path("lat");
        JsonNode lng = location.path("lng");
        if (!lat.isNumber() || !lng.isNumber()) {
            throw new OrderBusinessException(errorMessage);
        }
        // 两个接口默认使用 BD-09 经纬度。路线接口要求纬度在前，经度在后，最多六位小数。
        return formatCoordinate(lat.decimalValue()) + "," + formatCoordinate(lng.decimalValue());
    }

    private JsonNode requestResult(String path, String errorMessage, Object... uriVariables) {
        JsonNode response;
        try {
            // URI 模板负责编码中文地址和参数。HTTP 层错误只向调用方返回对应的业务提示。
            response = client.get().uri(path, uriVariables).accept(MediaType.APPLICATION_JSON)
                    .retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new OrderBusinessException(errorMessage);
        }
        // 百度业务错误也可能返回 HTTP 200。只有 status 为 0 且有结果对象时才继续解析。
        if (response == null || response.path("status").asInt(-1) != 0 || !response.path("result").isObject()) {
            throw new OrderBusinessException(errorMessage);
        }
        return response.path("result");
    }

    private static String formatCoordinate(BigDecimal coordinate) {
        return coordinate.setScale(6, RoundingMode.HALF_UP).toPlainString();
    }

    private static RestClient createClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        // 地图服务超时后及时结束下单请求，避免用户一直等待。
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder()
                .baseUrl("https://api.map.baidu.com")
                .requestFactory(requestFactory)
                .build();
    }
}

package com.example.billing.config;

import com.example.billing.licence.Features;
import com.example.billing.model.Extra;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.PathContainer;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.util.pattern.PathPatternParser;

import java.io.IOException;
import java.util.List;

/** Refuses the requests of options the shop did not buy; the screens only hide their buttons. */
@Configuration
public class ExtraConfig implements WebMvcConfigurer {

    private record Rule(String path, String parameter, Extra extra) {
    }

    private static Rule at(String path, Extra extra) {
        return new Rule(path, null, extra);
    }

    /** A rule for a request that carries something in this field. */
    private static Rule with(String path, String parameter, Extra extra) {
        return new Rule(path, parameter, extra);
    }

    private static final List<Rule> RULES = List.of(
            at("/setup/upi", Extra.FACTORY_UPI),
            at("/cafe/tables/online/**", Extra.CAFE_ONLINE),
            at("/cafe/setup/partners/**", Extra.CAFE_ONLINE),
            at("/cafe/menu/rates", Extra.CAFE_ONLINE),
            at("/cafe/bill/{id}/channel", Extra.CAFE_ONLINE),
            with("/cafe/tables/add", "channel", Extra.CAFE_ONLINE),
            at("/cafe/bill/{id}/kitchen", Extra.CAFE_KITCHEN_SLIP),
            at("/cafe/bill/{id}/move", Extra.CAFE_MOVE_SPLIT),
            at("/cafe/bill/{id}/join", Extra.CAFE_MOVE_SPLIT),
            at("/cafe/bill/{id}/split", Extra.CAFE_MOVE_SPLIT),
            at("/cafe/bill/{id}/pay-parts", Extra.CAFE_PART_PAYMENT),
            at("/cafe/setup/parcel", Extra.CAFE_PARCEL),
            at("/cafe/bill/upi", Extra.CAFE_UPI),
            at("/cafe/setup/upi", Extra.CAFE_UPI),
            at("/cafe/sales/trends/**", Extra.CAFE_TRENDS),
            with("/cafe/bill/**", "orderNo", Extra.CAFE_ONLINE),
            with("/cafe/bill/**", "discountValue", Extra.CAFE_DISCOUNT),
            with("/cafe/bill/**", "parcel", Extra.CAFE_PARCEL),
            at("/snacks/billing/online/**", Extra.SNACK_ONLINE),
            at("/snacks/setup/partners/**", Extra.SNACK_ONLINE),
            at("/snacks/items/rates", Extra.SNACK_ONLINE),
            at("/snacks/billing/channel", Extra.SNACK_ONLINE),
            at("/snacks/billing/hold", Extra.SNACK_HOLD),
            at("/snacks/billing/resume", Extra.SNACK_HOLD),
            at("/snacks/billing/drop", Extra.SNACK_HOLD),
            at("/snacks/setup/parcel", Extra.SNACK_PARCEL),
            at("/snacks/billing/upi", Extra.SNACK_UPI),
            at("/snacks/setup/upi", Extra.SNACK_UPI),
            at("/snacks/sales/trends/**", Extra.SNACK_TRENDS),
            with("/snacks/billing/pay", "orderNo", Extra.SNACK_ONLINE),
            with("/snacks/billing/pay", "discountValue", Extra.SNACK_DISCOUNT),
            with("/snacks/billing/pay", "parcel", Extra.SNACK_PARCEL));

    private final Features features;

    public ExtraConfig(Features features) {
        this.features = features;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws IOException {
                if (allowed(request)) {
                    return true;
                }
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return false;
            }
        });
    }

    private boolean allowed(HttpServletRequest request) {
        PathContainer path = PathContainer.parsePath(request.getRequestURI().substring(request.getContextPath().length()));
        return RULES.stream()
                .filter(rule -> !features.has(rule.extra()))
                .filter(rule -> rule.parameter() == null || !blank(request.getParameter(rule.parameter())))
                .noneMatch(rule -> PathPatternParser.defaultInstance.parse(rule.path()).matches(path));
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}

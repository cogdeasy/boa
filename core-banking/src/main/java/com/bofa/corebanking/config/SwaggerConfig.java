package com.bofa.corebanking.config;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import springfox.documentation.builders.ApiInfoBuilder;
import springfox.documentation.builders.PathSelectors;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.spi.DocumentationType;
import org.springframework.util.ReflectionUtils;
import org.springframework.web.servlet.mvc.method.RequestMappingInfoHandlerMapping;
import springfox.documentation.spring.web.plugins.Docket;
import springfox.documentation.spring.web.plugins.WebMvcRequestHandlerProvider;
import springfox.documentation.swagger2.annotations.EnableSwagger2WebMvc;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.List;

@Configuration
@EnableSwagger2WebMvc
public class SwaggerConfig {

    @Bean
    public Docket coreBankingApi() {
        return new Docket(DocumentationType.SWAGGER_2)
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.bofa.corebanking.web"))
                .paths(PathSelectors.ant("/api/v1/**"))
                .build()
                .apiInfo(new ApiInfoBuilder()
                        .title("Bank of America Core Banking API")
                        .description("Deposit accounts, postings, book transfers and teller operations")
                        .version("v1")
                        .build());
    }

    /**
     * Springfox 2.x cannot read handler mappings that use PathPattern matching, which Actuator's
     * always do on Spring Boot 2.6+. Hide those from it; the documented API is /api/v1/** only.
     */
    @Bean
    public static BeanPostProcessor springfoxAntPatternMappingsOnly() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof WebMvcRequestHandlerProvider) {
                    Field field = ReflectionUtils.findField(WebMvcRequestHandlerProvider.class, "handlerMappings");
                    ReflectionUtils.makeAccessible(field);
                    @SuppressWarnings("unchecked")
                    List<RequestMappingInfoHandlerMapping> mappings =
                            (List<RequestMappingInfoHandlerMapping>) ReflectionUtils.getField(field, bean);
                    for (Iterator<RequestMappingInfoHandlerMapping> it = mappings.iterator(); it.hasNext(); ) {
                        if (it.next().getPatternParser() != null) {
                            it.remove();
                        }
                    }
                }
                return bean;
            }
        };
    }
}

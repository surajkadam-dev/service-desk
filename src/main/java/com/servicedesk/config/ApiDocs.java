package com.servicedesk.config;

import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.*;
import org.springframework.context.annotation.*;
import org.springdoc.core.customizers.OpenApiCustomizer;

@Configuration
public class ApiDocs {
    @Bean
    OpenApiCustomizer deskContracts() {
        return api -> {
            api.setInfo(new Info().title("Secure IT Service Desk").version("2.0"));
            api.getComponents().addSecuritySchemes("access",new SecurityScheme()
                    .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT"));
            api.getPaths().forEach((path,item)->item.readOperations().forEach(operation->{
                if(!path.matches("/api/auth/(register|login|refresh)"))
                    operation.addSecurityItem(new SecurityRequirement().addList("access"));
                if(path.equals("/api/reports/download")) {
                    var content=new io.swagger.v3.oas.models.media.Content();
                    for(String mime:java.util.List.of("application/pdf","text/csv","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                        content.addMediaType(mime,new io.swagger.v3.oas.models.media.MediaType()
                                .schema(new io.swagger.v3.oas.models.media.BinarySchema()));
                    operation.getResponses().get("200").setContent(content);
                }
            }));
        };
    }
}

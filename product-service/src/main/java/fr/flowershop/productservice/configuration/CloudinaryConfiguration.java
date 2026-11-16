package fr.flowershop.productservice.configuration;

import com.cloudinary.Cloudinary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.Assert;

import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class CloudinaryConfiguration {

    @Bean
    public Cloudinary cloudinary(
            @Value("${flowershop.images.cloudinary.cloud-name}")
            String cloudName,
            @Value("${flowershop.images.cloudinary.api-key}")
            String apiKey,
            @Value("${flowershop.images.cloudinary.api-secret}")
            String apiSecret
    ) {
        Assert.hasText(cloudName, "Cloudinary cloud name is required");
        Assert.hasText(apiKey, "Cloudinary API key is required");
        Assert.hasText(apiSecret, "Cloudinary API secret is required");

        return new Cloudinary(Map.of(
                "cloud_name", cloudName,
                "api_key", apiKey,
                "api_secret", apiSecret,
                "secure", true
        ));
    }
}
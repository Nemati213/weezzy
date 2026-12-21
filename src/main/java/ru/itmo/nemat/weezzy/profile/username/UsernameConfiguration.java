package ru.itmo.nemat.weezzy.profile.username;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(UsernameProperties.class)
public class UsernameConfiguration {
}

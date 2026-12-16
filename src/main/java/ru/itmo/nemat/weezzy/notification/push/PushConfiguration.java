package ru.itmo.nemat.weezzy.notification.push;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import ru.itmo.nemat.weezzy.notification.push.fcm.FcmPushSender;
import ru.itmo.nemat.weezzy.notification.push.fcm.GoogleFcmAccessTokenSource;
import tools.jackson.databind.ObjectMapper;

import java.net.http.HttpClient;
import java.nio.file.Path;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PushProperties.class)
class PushConfiguration {

	@Bean
	PushSender pushSender(PushProperties properties, ObjectMapper objectMapper) {
		if (properties.provider() == PushProperties.Provider.LOG) {
			return new LoggingPushSender();
		}
		PushProperties.Fcm fcm = properties.fcm();
		GoogleFcmAccessTokenSource tokenSource =
				GoogleFcmAccessTokenSource.fromFile(Path.of(fcm.credentialsFile()));
		String projectId = fcm.projectId() != null && !fcm.projectId().isBlank()
				? fcm.projectId()
				: tokenSource.projectId().orElseThrow(() -> new IllegalStateException(
						"app.push.fcm.project-id is required when credentials have no project id"
				));
		JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(fcm.connectTimeout()).build()
		);
		requestFactory.setReadTimeout(fcm.readTimeout());
		RestClient restClient = RestClient.builder()
				.baseUrl(fcm.baseUrl())
				.requestFactory(requestFactory)
				.build();
		return new FcmPushSender(restClient, tokenSource, projectId, properties.ttl(), objectMapper);
	}
}

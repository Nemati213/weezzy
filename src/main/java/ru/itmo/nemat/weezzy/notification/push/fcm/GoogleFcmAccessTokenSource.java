package ru.itmo.nemat.weezzy.notification.push.fcm;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import ru.itmo.nemat.weezzy.notification.push.PushDeliveryException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public class GoogleFcmAccessTokenSource implements FcmAccessTokenSource {
	private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

	private final GoogleCredentials credentials;

	private GoogleFcmAccessTokenSource(GoogleCredentials credentials) {
		this.credentials = credentials;
	}

	public static GoogleFcmAccessTokenSource fromFile(Path path) {
		try (InputStream input = Files.newInputStream(path)) {
			return new GoogleFcmAccessTokenSource(
					GoogleCredentials.fromStream(input).createScoped(List.of(SCOPE))
			);
		} catch (IOException exception) {
			throw new IllegalStateException(
					"Cannot read Firebase service account credentials from " + path,
					exception
			);
		}
	}

	public Optional<String> projectId() {
		return credentials instanceof ServiceAccountCredentials serviceAccount
				? Optional.ofNullable(serviceAccount.getProjectId())
				: Optional.empty();
	}

	@Override
	public String accessToken() {
		try {
			credentials.refreshIfExpired();
			return credentials.getAccessToken().getTokenValue();
		} catch (IOException exception) {
			throw new PushDeliveryException("Cannot obtain FCM access token", exception);
		}
	}
}

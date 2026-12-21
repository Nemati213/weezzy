package ru.itmo.nemat.weezzy.profile.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import ru.itmo.nemat.weezzy.profile.username.Usernames;

public record CreateProfileRequest(
		@NotBlank
		@Size(max = 80)
		String displayName,

		@Pattern(regexp = Usernames.PATTERN, message = Usernames.MESSAGE)
		String username,

		@Size(max = 500)
		String bio,

		@Size(max = 64)
		String telegram,

		@Size(max = 120)
		String faculty,

		@Size(max = 160)
		String studyProgram,

		@Min(1)
		@Max(6)
		Integer course
) {
}

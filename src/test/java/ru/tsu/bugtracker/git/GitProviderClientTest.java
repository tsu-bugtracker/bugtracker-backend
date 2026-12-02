package ru.tsu.bugtracker.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import ru.tsu.bugtracker.common.exception.UnprocessableEntityException;
import ru.tsu.bugtracker.git.GitProviderClient.GitCommitPayload;

class GitProviderClientTest {

	private static final String GITHUB_REPOSITORY_URL = "https://github.com/tsu/bugtracker";

	private static final String GITLAB_REPOSITORY_URL = "https://gitlab.com/tsu/bugtracker";

	private static final Instant COMMITTED_AT = Instant.parse("2026-11-20T10:15:30Z");

	private static final Instant MERGE_REQUEST_CREATED_AT = Instant.parse("2026-11-21T08:00:00Z");

	private RestClient.Builder builder;

	private MockRestServiceServer server;

	private GitProviderClient client;

	@BeforeEach
	void setUp() {
		builder = RestClient.builder();
		server = MockRestServiceServer.bindTo(builder).build();

		GitProperties props = new GitProperties();
		props.setMode("live");
		props.setGithubApiUrl("https://api.github.com");
		props.setGitlabApiUrl("https://gitlab.com/api/v4");

		client = new GitProviderClient(builder, props);
	}

	@Test
	void verifyRepositoryAccessible_githubAndGitlab_success() {
		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess("{\"id\": 1}", MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://gitlab.com/api/v4/projects/tsu%2Fbugtracker"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess("{\"id\": 2}", MediaType.APPLICATION_JSON));

		client.verifyRepositoryAccessible(GITHUB_REPOSITORY_URL, GitProvider.GITHUB, null);
		client.verifyRepositoryAccessible(GITLAB_REPOSITORY_URL, GitProvider.GITLAB, null);

		server.verify();
	}

	@Test
	void verifyRepositoryAccessible_throws422WhenExternalReturnsNotFound() {
		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withStatus(HttpStatus.NOT_FOUND));

		assertThrows(
				UnprocessableEntityException.class,
				() -> client.verifyRepositoryAccessible(GITHUB_REPOSITORY_URL, GitProvider.GITHUB, null));

		server.verify();
	}

	@Test
	void fetchCommitsAndMergeRequests_github_parsesCommitsAndPullRequests() {
		String commitsJson = """
				[
				  {
				    "sha": "abc123",
				    "commit": {
				      "message": "Fix null pointer",
				      "author": {
				        "name": "Jane Developer",
				        "date": "2026-11-20T10:15:30Z"
				      }
				    }
				  }
				]
				""";

		String pullRequestsJson = """
				[
				  {
				    "html_url": "https://github.com/tsu/bugtracker/pull/42",
				    "title": "Add commit verification",
				    "user": {
				      "login": "jane-dev"
				    },
				    "created_at": "2026-11-21T08:00:00Z"
				  }
				]
				""";

		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker/commits?per_page=30&sha=main"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess(commitsJson, MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker/pulls?state=all&per_page=20"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess(pullRequestsJson, MediaType.APPLICATION_JSON));

		List<GitCommitPayload> payloads = client.fetchCommitsAndMergeRequests(
				integration(GitProvider.GITHUB, GITHUB_REPOSITORY_URL), "main", null);

		assertEquals(2, payloads.size());

		GitCommitPayload commit = payloads.get(0);
		assertEquals(GitCommitType.COMMIT, commit.type());
		assertEquals("abc123", commit.commitHash());
		assertNull(commit.mergeRequestUrl());
		assertEquals("Fix null pointer", commit.title());
		assertEquals("Jane Developer", commit.authorName());
		assertEquals(COMMITTED_AT, commit.committedAt());
		assertEquals("main", commit.branch());

		GitCommitPayload mergeRequest = payloads.get(1);
		assertEquals(GitCommitType.MERGE_REQUEST, mergeRequest.type());
		assertNull(mergeRequest.commitHash());
		assertEquals("https://github.com/tsu/bugtracker/pull/42", mergeRequest.mergeRequestUrl());
		assertEquals("Add commit verification", mergeRequest.title());
		assertEquals("jane-dev", mergeRequest.authorName());
		assertEquals(MERGE_REQUEST_CREATED_AT, mergeRequest.committedAt());
		assertEquals("main", mergeRequest.branch());

		server.verify();
	}

	@Test
	void verifyCommitOrMergeRequest_github_returnsMetadataAndThrows422OnMissing() {
		String commitJson = """
				{
				  "sha": "abc123",
				  "commit": {
				    "message": "Fix null pointer",
				    "author": {
				      "name": "Jane Developer",
				      "date": "2026-11-20T10:15:30Z"
				    }
				  }
				}
				""";

		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker/commits/abc123"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withSuccess(commitJson, MediaType.APPLICATION_JSON));

		server.expect(requestTo("https://api.github.com/repos/tsu/bugtracker/pulls/999"))
			.andExpect(method(HttpMethod.GET))
			.andRespond(withStatus(HttpStatus.NOT_FOUND));

		GitCommitPayload payload = client.verifyCommitOrMergeRequest(
				integration(GitProvider.GITHUB, GITHUB_REPOSITORY_URL), "abc123", null);

		assertEquals(GitCommitType.COMMIT, payload.type());
		assertEquals("abc123", payload.commitHash());
		assertNull(payload.mergeRequestUrl());
		assertEquals("Fix null pointer", payload.title());
		assertEquals("Jane Developer", payload.authorName());
		assertEquals(COMMITTED_AT, payload.committedAt());

		assertThrows(
				UnprocessableEntityException.class,
				() -> client.verifyCommitOrMergeRequest(
						integration(GitProvider.GITHUB, GITHUB_REPOSITORY_URL),
						null,
						"https://github.com/tsu/bugtracker/pull/999"));

		server.verify();
	}

	private GitIntegration integration(GitProvider provider, String repositoryUrl) {
		GitIntegration integration = new GitIntegration();
		integration.setRepositoryUrl(repositoryUrl);
		integration.setProvider(provider);
		return integration;
	}

}

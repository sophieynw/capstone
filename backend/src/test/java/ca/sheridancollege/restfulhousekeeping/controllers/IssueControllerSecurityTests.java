package ca.sheridancollege.restfulhousekeeping.controllers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ca.sheridancollege.restfulhousekeeping.beans.Cleaning;
import ca.sheridancollege.restfulhousekeeping.beans.Issue;
import ca.sheridancollege.restfulhousekeeping.beans.Property;
import ca.sheridancollege.restfulhousekeeping.beans.Role;
import ca.sheridancollege.restfulhousekeeping.beans.User;
import ca.sheridancollege.restfulhousekeeping.config.JwtAuthenticationFilter;
import ca.sheridancollege.restfulhousekeeping.config.SecurityConfig;
import ca.sheridancollege.restfulhousekeeping.repositories.CleaningRepository;
import ca.sheridancollege.restfulhousekeeping.repositories.IssueRepository;
import ca.sheridancollege.restfulhousekeeping.repositories.UserRepository;

// checks who is allowed to see, report, edit and resolve issues
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = {IssueControllerSecurityTests.TestConfig.class, SecurityConfig.class})
class IssueControllerSecurityTests {

    @Autowired WebApplicationContext context;
    @Autowired IssueRepository issueRepository;
    @Autowired CleaningRepository cleaningRepository;
    @Autowired UserRepository userRepository;
    MockMvc mvc;

    User manager = user(1L, "sophie", Role.MANAGER);
    User otherManager = user(5L, "other", Role.MANAGER);
    User cleaner = user(2L, "robert", Role.CLEANER);
    User otherCleaner = user(3L, "katie", Role.CLEANER);

    Property property;
    Cleaning cleaning;
    Issue issue;

    @BeforeEach
    void setUp() {
        reset(issueRepository, cleaningRepository, userRepository);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();

        property = Property.builder().id(10L).name("Lakeshore Studio").manager(manager).build();
        cleaning = Cleaning.builder().id(20L).property(property).cleaner(cleaner).build();
        issue = Issue.builder().id(30L).property(property).reportedBy(cleaner)
                .issueType("Damage").description("Broken lamp").build();

        // the repository only finds an issue for the manager who owns the property
        when(issueRepository.findByIdAndProperty_Manager_Id(30L, manager.getId()))
                .thenReturn(Optional.of(issue));
        when(issueRepository.findByIdAndProperty_Manager_Id(30L, otherManager.getId()))
                .thenReturn(Optional.empty());
        when(issueRepository.save(any(Issue.class))).thenAnswer(call -> call.getArgument(0));
    }

    // ---- resolving (deleting) issues ----

    @Test
    void cleanerCannotResolveAnIssue() throws Exception {
        mvc.perform(as(cleaner, delete("/issues/30"))).andExpect(status().isForbidden());

        verify(issueRepository, never()).delete(any());
    }

    @Test
    void loggedOutUserCannotResolveAnIssue() throws Exception {
        mvc.perform(delete("/issues/30")).andExpect(status().isForbidden());

        verify(issueRepository, never()).delete(any());
    }

    @Test
    void managerCannotResolveAnotherManagersIssue() throws Exception {
        mvc.perform(as(otherManager, delete("/issues/30"))).andExpect(status().isNotFound());

        verify(issueRepository, never()).delete(any());
    }

    @Test
    void managerCanResolveIssueOnOwnProperty() throws Exception {
        mvc.perform(as(manager, delete("/issues/30"))).andExpect(status().isNoContent());

        verify(issueRepository).delete(issue);
    }

    // ---- editing issues ----

    @Test
    void cleanerCannotEditAnIssue() throws Exception {
        mvc.perform(as(cleaner, put("/issues/30").content(issueBody())))
                .andExpect(status().isForbidden());

        assertThat(issue.getDescription()).isEqualTo("Broken lamp");
    }

    @Test
    void managerCannotEditAnotherManagersIssue() throws Exception {
        mvc.perform(as(otherManager, put("/issues/30").content(issueBody())))
                .andExpect(status().isNotFound());

        assertThat(issue.getDescription()).isEqualTo("Broken lamp");
    }

    @Test
    void managerCanEditIssueOnOwnProperty() throws Exception {
        mvc.perform(as(manager, put("/issues/30").content(issueBody())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Lamp shade is cracked"));

        assertThat(issue.getDescription()).isEqualTo("Lamp shade is cracked");
    }

    // ---- reporting issues ----

    @Test
    void assignedCleanerCanReportAnIssue() throws Exception {
        when(cleaningRepository.findById(20L)).thenReturn(Optional.of(cleaning));
        when(userRepository.findById(cleaner.getId())).thenReturn(Optional.of(cleaner));

        mvc.perform(as(cleaner, post("/issues").content(newIssueBody())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.propertyId").value(10))
                .andExpect(jsonPath("$.reportedById").value(2));
    }

    @Test
    void cleanerCannotReportIssueOnSomeoneElsesCleaning() throws Exception {
        when(cleaningRepository.findById(20L)).thenReturn(Optional.of(cleaning));

        mvc.perform(as(otherCleaner, post("/issues").content(newIssueBody())))
                .andExpect(status().isForbidden());

        verify(issueRepository, never()).save(any());
    }

    // ---- listing issues ----

    @Test
    void managerOnlyListsIssuesForTheirOwnProperties() throws Exception {
        when(issueRepository.findByProperty_Manager_IdOrderByReportedAtDesc(manager.getId()))
                .thenReturn(List.of(issue));

        mvc.perform(as(manager, get("/issues")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(30));

        // the list is always looked up by the logged-in manager's id
        verify(issueRepository).findByProperty_Manager_IdOrderByReportedAtDesc(manager.getId());
    }

    private MockHttpServletRequestBuilder as(User user, MockHttpServletRequestBuilder request) {
        Authentication auth = new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities());
        return request.with(authentication(auth)).contentType(MediaType.APPLICATION_JSON);
    }

    private static String issueBody() {
        return "{\"issueType\":\"Damage\",\"description\":\"Lamp shade is cracked\"}";
    }

    private static String newIssueBody() {
        return "{\"cleaningId\":20,\"issueType\":\"Damage\",\"description\":\"Broken lamp\"}";
    }

    private static User user(Long id, String username, Role role) {
        return User.builder().id(id).username(username).firstName(username)
                .lastName("Test").role(role).build();
    }

    @Configuration
    @EnableWebMvc
    @Import(IssueController.class)
    static class TestConfig {
        @Bean IssueRepository issueRepository() { return mock(IssueRepository.class); }
        @Bean CleaningRepository cleaningRepository() { return mock(CleaningRepository.class); }
        @Bean UserRepository userRepository() { return mock(UserRepository.class); }
        @Bean JwtAuthenticationFilter jwtAuthenticationFilter() {
            // tests log users in with Spring Security's test helpers, not real tokens
            return new JwtAuthenticationFilter(null, null);
        }
        @Bean AuthenticationProvider authenticationProvider() {
            return new AuthenticationProvider() {
                public Authentication authenticate(Authentication auth) { return auth; }
                public boolean supports(Class<?> type) { return false; }
            };
        }
    }
}
package com.quantora.backend.conversation;

import com.jayway.jsonpath.JsonPath;
import com.quantora.backend.common.exception.BadRequestException;
import com.quantora.backend.common.exception.ConflictException;
import com.quantora.backend.common.exception.NotFoundException;
import com.quantora.backend.conversation.repository.ConversationRepository;
import com.quantora.backend.conversation.repository.MessageRepository;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.support.ApiTestSupport;
import com.quantora.backend.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConversationApiTest extends ApiTestSupport {

    private static final String PATH = "/api/conversations";

    @Autowired private ConversationService service;
    @Autowired private ConversationRepository conversations;
    @Autowired private MessageRepository messages;
    @Autowired private UserRepository users;

    @Test
    void createsReadsRenamesAndDeletesConversationWithItsMessages() throws Exception {
        Session owner = register(uniqueEmail("conversation-crud"));
        UUID id = create(owner, "  First question  ");
        String path = PATH + "/" + id;
        mockMvc.perform(get(path).with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()))
                .andExpect(jsonPath("$.title").value("First question"))
                .andExpect(jsonPath("$.createdAt").isString())
                .andExpect(jsonPath("$.updatedAt").isString())
                .andExpect(jsonPath("$.userId").doesNotExist());

        mockMvc.perform(patch(path).contentType("application/json").content(json(Map.of("title", "Renamed")))
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Renamed"));

        UUID messageId = service.appendUserMessage(userId(owner), id, "Question", UUID.randomUUID()).id();
        mockMvc.perform(delete(path).with(bearer(owner.accessToken()))).andExpect(status().isNoContent());
        mockMvc.perform(get(path).with(bearer(owner.accessToken()))).andExpect(status().isNotFound());
        assertThat(messages.findById(messageId)).isEmpty();
    }

    @Test
    void listsOwnedConversationsByRecentActivityWithTitleSearchAndPagination() throws Exception {
        Session owner = register(uniqueEmail("conversation-list"));
        Session other = register(uniqueEmail("conversation-list-other"));
        UUID oldest = create(owner, "Growth thesis");
        UUID newer = create(owner, "growth research");
        create(owner, "Portfolio");
        create(other, "Growth confidential");
        service.appendAssistantMessage(userId(owner), oldest, "Answer");

        mockMvc.perform(get(PATH).param("q", " GrOwTh ").param("size", "1")
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(oldest.toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(1))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.hasNext").value(true));
        mockMvc.perform(get(PATH).param("q", "growth").param("page", "1").param("size", "1")
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(newer.toString()))
                .andExpect(jsonPath("$.hasNext").value(false));
        mockMvc.perform(get(PATH).param("q", "%").with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty());
    }

    @Test
    void persistsMessagesInSequenceAndReusesClientMessageIdOnRetry() throws Exception {
        Session owner = register(uniqueEmail("conversation-messages"));
        Long ownerId = userId(owner);
        UUID id = create(owner, "Question");
        UUID key = UUID.randomUUID();

        var user = service.appendUserMessage(ownerId, id, "  First question  ", key);
        var assistant = service.appendAssistantMessage(ownerId, id, "First response");
        var secondUser = service.appendUserMessage(ownerId, id, "Second question", UUID.randomUUID());
        assertThat(service.appendUserMessage(ownerId, id, "  First question  ", key)).isEqualTo(user);
        assertThatThrownBy(() -> service.appendUserMessage(ownerId, id, "Different question", key))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.appendAssistantMessage(ownerId, id, " \n "))
                .isInstanceOf(BadRequestException.class);

        mockMvc.perform(get(PATH + "/" + id + "/messages").param("size", "2")
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].id").value(user.id().toString()))
                .andExpect(jsonPath("$.items[0].conversationId").value(id.toString()))
                .andExpect(jsonPath("$.items[0].sequenceNumber").value(1))
                .andExpect(jsonPath("$.items[0].role").value("USER"))
                .andExpect(jsonPath("$.items[0].content").value("  First question  "))
                .andExpect(jsonPath("$.items[0].clientMessageId").value(key.toString()))
                .andExpect(jsonPath("$.items[1].id").value(assistant.id().toString()))
                .andExpect(jsonPath("$.items[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$.items[1].sequenceNumber").value(2));
        mockMvc.perform(get(PATH + "/" + id + "/messages").param("page", "1").param("size", "2")
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(secondUser.id().toString()))
                .andExpect(jsonPath("$.items[0].sequenceNumber").value(3));
        mockMvc.perform(jsonPost(PATH + "/" + id + "/messages", Map.of("role", "ASSISTANT", "content", "Injected"))
                        .with(bearer(owner.accessToken())))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void requiresAuthenticationAndHidesOtherUsersConversationsAndMessages() throws Exception {
        Session owner = register(uniqueEmail("conversation-owner"));
        Session other = register(uniqueEmail("conversation-stranger"));
        UUID id = create(owner, "Private");
        String path = PATH + "/" + id;
        service.appendUserMessage(userId(owner), id, "Private question", UUID.randomUUID());

        mockMvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mockMvc.perform(jsonPost(PATH, Map.of("title", "Anonymous"))).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path + "/messages")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(path).with(bearer(other.accessToken()))).andExpect(status().isNotFound());
        mockMvc.perform(get(path + "/messages").with(bearer(other.accessToken())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Conversation not found"));
        mockMvc.perform(patch(path).contentType("application/json").content(json(Map.of("title", "Hijack")))
                        .with(bearer(other.accessToken())))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(path).with(bearer(other.accessToken()))).andExpect(status().isNotFound());
        assertThatThrownBy(() -> service.appendAssistantMessage(userId(other), id, "Injected"))
                .isInstanceOf(NotFoundException.class);
        mockMvc.perform(get(path).with(bearer(owner.accessToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Private"));
    }

    @Test
    void rejectsInvalidTitlesIdentifiersAndPageRequests() throws Exception {
        Session owner = register(uniqueEmail("conversation-invalid"));
        var auth = bearer(owner.accessToken());
        UUID id = create(owner, "Title");
        for (String invalidTitle : new String[]{"", " \t ", "x".repeat(161)}) {
            mockMvc.perform(jsonPost(PATH, Map.of("title", invalidTitle)).with(auth))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.title").isString());
        }
        mockMvc.perform(jsonPost(PATH, Map.of()).with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(patch(PATH + "/" + id).contentType("application/json").content(json(Map.of("title", " ")))
                .with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH + "/not-a-uuid").with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH).param("page", "-1").with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH).param("page", "bad").with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH).param("size", "101").with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH).param("q", "x".repeat(161)).with(auth)).andExpect(status().isBadRequest());
        mockMvc.perform(get(PATH + "/" + id + "/messages").param("size", "0").with(auth))
                .andExpect(status().isBadRequest());
    }

    @Test
    void accountDeletionRemovesOnlyTheOwnersConversationAndMessages() throws Exception {
        Session owner = register(uniqueEmail("conversation-account-deletion"));
        Session other = register(uniqueEmail("conversation-account-retained"));
        UUID id = create(owner, "Delete");
        UUID otherId = create(other, "Keep");
        UUID message = service.appendAssistantMessage(userId(owner), id, "Delete too").id();
        UUID retained = service.appendAssistantMessage(userId(other), otherId, "Keep too").id();

        mockMvc.perform(delete("/api/users/me").contentType("application/json")
                        .content(json(Map.of("password", PASSWORD))).with(bearer(owner.accessToken())))
                .andExpect(status().isNoContent());

        assertThat(conversations.findById(id)).isEmpty();
        assertThat(messages.findById(message)).isEmpty();
        assertThat(conversations.findById(otherId)).isPresent();
        assertThat(messages.findById(retained)).isPresent();
        mockMvc.perform(get(PATH).with(bearer(owner.accessToken()))).andExpect(status().isUnauthorized());
    }

    private UUID create(Session session, String title) throws Exception {
        String body = mockMvc.perform(jsonPost(PATH, Map.of("title", title)).with(bearer(session.accessToken())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(JsonPath.read(body, "$.id"));
    }

    private Long userId(Session session) {
        return users.findByEmailIgnoreCase(session.email()).orElseThrow().getId();
    }
}

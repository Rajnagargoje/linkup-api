package com.linkup.user.repository;


import com.linkup.user.entity.chat.ChatMessage;
import org.springframework.data.domain.Page;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    // Count across all conversations, including deleted messages, so the allowance cannot be reset.
    @Query("select count(m) from ChatMessage m where m.sender.publicId = :sender and m.conversation.type = com.linkup.user.utils.ConversationType.DIRECT and exists (select p.id from ConversationParticipant p where p.conversation = m.conversation and p.user.publicId = :recipient)")
    long countBetween(String sender, String recipient);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"sender", "replyToMessage", "replyToMessage.sender"})
    Page<ChatMessage> findByConversationIdOrderByCreatedAtDesc(
            Long conversationId,
            Pageable pageable
    );

    @Query("""
        SELECT COUNT(m)
        FROM ChatMessage m
        WHERE m.conversation.id = :conversationId
          AND m.sender.publicId <> :currentUserPublicId
          AND (:lastReadMessageId IS NULL OR m.id > :lastReadMessageId)
          AND m.deletedForEveryone = false
    """)
    long countUnreadMessages(
            @Param("conversationId") Long conversationId,
            @Param("currentUserPublicId") String currentUserPublicId,
            @Param("lastReadMessageId") Long lastReadMessageId
    );

    @Query("""
        SELECT m.conversation.id, COUNT(m) FROM ChatMessage m
        JOIN ConversationParticipant p ON p.conversation = m.conversation
        WHERE p.user.publicId = :currentUserPublicId
          AND m.sender.publicId <> :currentUserPublicId
          AND m.id > COALESCE(p.lastReadMessageId, 0)
          AND m.deletedForEveryone = false
        GROUP BY m.conversation.id
    """)
    List<Object[]> countUnreadByConversation(@Param("currentUserPublicId") String currentUserPublicId);

    @Query("""
        SELECT p.user.publicId, COUNT(m) FROM ChatMessage m
        JOIN ConversationParticipant p ON p.conversation = m.conversation
        WHERE m.sender.publicId = :sender
          AND m.conversation.type = com.linkup.user.utils.ConversationType.DIRECT
          AND p.user.publicId <> :sender
        GROUP BY p.user.publicId
    """)
    List<Object[]> countDirectByRecipient(@Param("sender") String sender);
}

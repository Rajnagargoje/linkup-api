package com.linkup.user.service.impl;



import com.linkup.user.dto.chat.ConversationResponse;
import com.linkup.user.entity.User;
import com.linkup.user.entity.chat.ChatMessage;
import com.linkup.user.entity.chat.Conversation;
import com.linkup.user.entity.chat.ConversationParticipant;
import com.linkup.user.repository.*;
import com.linkup.user.service.ConversationService;
import com.linkup.user.utils.ConversationType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class ConversationServiceImpl
        implements ConversationService {

    private final ConversationRepository conversationRepository;

    private final ConversationParticipantRepository
            participantRepository;

    private final ChatMessageRepository chatMessageRepository;

    private final ConnectionRepository connectionRepository;

    private final UserRepository userRepository;
    private final com.linkup.user.service.ChatRelationshipPolicy chatPolicy;
    private final com.linkup.user.notification.NotificationService notifications;

    @Override
    public ConversationResponse getOrCreateDirectConversation(
            String currentUsername,
            String friendPublicId
    ) {

        User currentUser =
                getUserByUsername(currentUsername);

        User friend =
                userRepository.findByPublicId(friendPublicId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Friend not found"
                                )
                        );

        if (currentUser.getId()
                .equals(friend.getId())) {

            throw new IllegalArgumentException(
                    "You cannot chat with yourself"
            );
        }

        chatPolicy.ensureDirectMessage(currentUser, friend);

        Conversation conversation =
                conversationRepository
                        .findDirectConversation(
                                currentUser.getPublicId(),
                                friend.getPublicId(),
                                ConversationType.DIRECT
                        )
                        .orElseGet(() ->
                                createConversation(
                                        currentUser,
                                        friend
                                )
                        );

        return mapToResponse(
                conversation,
                currentUser
        );
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConversationResponse> getMyConversations(
            String currentUsername
    ) {

        User currentUser =
                getUserByUsername(currentUsername);

        var participants = participantRepository
                .findByUserPublicIdOrderByConversationUpdatedAtDesc(
                        currentUser.getPublicId(),
                        org.springframework.data.domain.PageRequest.of(0, 100))
                .stream().filter(participant -> !participant.isArchived()).toList();
        var friendIds = participants.stream()
                .flatMap(participant -> participant.getConversation().getParticipants().stream())
                .map(participant -> participant.getUser().getPublicId())
                .filter(id -> !id.equals(currentUser.getPublicId())).distinct().toList();
        var hidden = chatPolicy.hiddenTargets("u:" + currentUser.getPublicId(),
                friendIds.stream().map(id -> "u:" + id).toList());
        var pairKeys = friendIds.stream().map(id -> currentUser.getPublicId().compareTo(id) < 0
                ? currentUser.getPublicId() + ":" + id : id + ":" + currentUser.getPublicId()).toList();
        var friendSet = new java.util.HashSet<String>();
        if (!pairKeys.isEmpty()) connectionRepository.findByPairKeyIn(pairKeys).stream()
                .filter(c -> c.getStatus() == com.linkup.user.utils.ConnectionStatus.ACCEPTED)
                .forEach(c -> {
                    friendSet.add(c.getSender().getPublicId());
                    friendSet.add(c.getReceiver().getPublicId());
                });
        var unread = new java.util.HashMap<Long, Long>();
        chatMessageRepository.countUnreadByConversation(currentUser.getPublicId())
                .forEach(row -> unread.put((Long) row[0], (Long) row[1]));
        var introCounts = new java.util.HashMap<String, Long>();
        chatMessageRepository.countDirectByRecipient(currentUser.getPublicId())
                .forEach(row -> introCounts.put((String) row[0], (Long) row[1]));
        return participants.stream()
                .map(participant -> mapToResponse(participant.getConversation(), currentUser,
                        unread.getOrDefault(participant.getConversation().getId(), 0L),
                        friendSet, introCounts))
                .filter(conversation -> !"DIRECT".equals(conversation.type())
                        || !hidden.contains("u:" + conversation.friendPublicId()))
                .toList();
    }

    @Override
    @Transactional
    public void markAsRead(
            Long conversationId,
            String username,
            Long messageId
    ) {

        User currentUser = userRepository
                .findByUsername(username)
                .orElseThrow(() ->
                        new IllegalArgumentException("User not found")
                );


        ConversationParticipant participant =
                participantRepository
                        .findByConversationIdAndUserPublicId(
                                conversationId,
                                currentUser.getPublicId()
                        )
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "You are not part of this conversation"
                                )
                        );


        ChatMessage message =
                chatMessageRepository
                        .findById(messageId)
                        .orElseThrow(() ->
                                new IllegalArgumentException(
                                        "Message not found"
                                )
                        );


        if (!message.getConversation()
                .getId()
                .equals(conversationId)) {

            throw new IllegalArgumentException(
                    "Message does not belong to this conversation"
            );
        }


        Long previousReadMessageId =
                participant.getLastReadMessageId();


        if (previousReadMessageId == null ||
                messageId > previousReadMessageId) {

            participant.setLastReadMessageId(messageId);
            notifications.readMessages(currentUser, conversationId, messageId);

            participantRepository.save(participant);
        }
    }

    @Override
    public void setMuted(
            Long conversationId,
            String currentUsername,
            boolean muted
    ) {

        ConversationParticipant participant =
                getParticipant(
                        conversationId,
                        currentUsername
                );

        participant.setMuted(muted);

        participantRepository.save(
                participant
        );
    }

    @Override
    public void setArchived(
            Long conversationId,
            String currentUsername,
            boolean archived
    ) {

        ConversationParticipant participant =
                getParticipant(
                        conversationId,
                        currentUsername
                );

        participant.setArchived(archived);

        participantRepository.save(
                participant
        );
    }

    @Override
    public void setPinned(
            Long conversationId,
            String currentUsername,
            boolean pinned
    ) {

        ConversationParticipant participant =
                getParticipant(
                        conversationId,
                        currentUsername
                );

        participant.setPinned(pinned);

        participantRepository.save(
                participant
        );
    }

    private Conversation createConversation(
            User user1,
            User user2
    ) {

        Conversation conversation =
                Conversation.builder()
                        .type(ConversationType.DIRECT)
                        .build();

        conversation =
                conversationRepository.save(
                        conversation
                );

        ConversationParticipant p1 =
                ConversationParticipant.builder()
                        .conversation(conversation)
                        .user(user1)
                        .build();

        ConversationParticipant p2 =
                ConversationParticipant.builder()
                        .conversation(conversation)
                        .user(user2)
                        .build();

        participantRepository.saveAll(
                List.of(p1, p2)
        );

        conversation.setParticipants(
                new ArrayList<>(
                        List.of(p1, p2)
                )
        );

        return conversation;
    }

    private ConversationParticipant getParticipant(
            Long conversationId,
            String username
    ) {

        User user =
                getUserByUsername(username);

        return participantRepository
                .findByConversationIdAndUserPublicId(
                        conversationId,
                        user.getPublicId()
                )
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "You are not a participant of this conversation"
                        )
                );
    }

    private User getUserByUsername(
            String username
    ) {

        return userRepository
                .findByUsername(username)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "User not found"
                        )
                );
    }

    private ConversationResponse mapToResponse(Conversation conversation, User currentUser) {
        return mapToResponse(conversation, currentUser, null, null, null);
    }

    private ConversationResponse mapToResponse(
            Conversation conversation,
            User currentUser,
            Long unreadOverride,
            java.util.Set<String> friendSet,
            java.util.Map<String, Long> introCounts
    ) {

        ConversationParticipant currentParticipant =
                conversation.getParticipants()
                        .stream()
                        .filter(participant ->
                                participant.getUser()
                                        .getId()
                                        .equals(currentUser.getId())
                        )
                        .findFirst()
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Current user is not a participant"
                                )
                        );

        User friend =
                conversation.getParticipants()
                        .stream()
                        .map(ConversationParticipant::getUser)
                        .filter(user ->
                                !user.getId().equals(currentUser.getId())
                        )
                        .findFirst()
                        .orElseThrow(() ->
                                new IllegalStateException(
                                        "Friend not found in conversation"
                                )
                        );


        long unreadCount = unreadOverride != null ? unreadOverride
                : chatMessageRepository.countUnreadMessages(
                        conversation.getId(),
                        currentUser.getPublicId(),
                        currentParticipant.getLastReadMessageId());


        return new ConversationResponse(
                conversation.getId(),
                conversation.getType().name(),

                friend.getPublicId(),
                friend.getUsername(),
                friend.getProfilePhoto(),
                friend.getAge(),
                friend.getPublicOnline(),
                friend.getPublicLastSeenAt(),

                conversation.getLastMessagePreview(),
                conversation.getUpdatedAt(),

                unreadCount,

                currentParticipant.isMuted(),
                currentParticipant.isArchived(),
                currentParticipant.isPinned(),
                friendSet != null ? friendSet.contains(friend.getPublicId())
                        : chatPolicy.friends("u:" + currentUser.getPublicId(), "u:" + friend.getPublicId()),
                (int) Math.max(0, 3 - (introCounts != null
                        ? introCounts.getOrDefault(friend.getPublicId(), 0L)
                        : chatMessageRepository.countBetween(currentUser.getPublicId(), friend.getPublicId())))
        );
    }
}

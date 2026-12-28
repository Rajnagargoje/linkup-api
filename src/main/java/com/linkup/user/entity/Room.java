package com.linkup.user.entity;

import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.mongodb.core.mapping.Document;

import java.util.ArrayList;
import java.util.List;


@Document(collection = "rooms")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Room {

    @Id
    private String id; // Mongo db : unique Identifier
    @org.springframework.data.mongodb.core.index.Indexed(unique = true)
    private String roomId;
    private List<Message> messages = new ArrayList<>();

}

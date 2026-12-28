package com.linkup.user.controller;

import com.linkup.user.service.SystemRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/rooms/system")
@RequiredArgsConstructor
public class SystemRoomController {
    private final SystemRoomService rooms;

    @GetMapping
    public org.springframework.http.ResponseEntity<List<SystemRoomService.SystemRoom>> list() {
        return org.springframework.http.ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofMinutes(10)).cachePublic())
                .body(rooms.list());
    }

    @PostMapping("/{roomId}/join")
    public SystemRoomService.SystemRoom join(@PathVariable String roomId) { return rooms.join(roomId); }
}

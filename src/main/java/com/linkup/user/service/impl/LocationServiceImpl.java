package com.linkup.user.service.impl;


import com.linkup.user.dto.request.LocationUpdateRequest;
import com.linkup.user.dto.response.NearbyPersonResponse;
import com.linkup.user.entity.User;
import com.linkup.user.repository.ConnectionRepository;
import com.linkup.user.repository.UserRepository;
import com.linkup.user.service.LocationService;
import com.linkup.user.utils.ConnectionStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class LocationServiceImpl implements LocationService {

    private final UserRepository userRepository;

    private final ConnectionRepository connectionRepository;
    private final com.linkup.user.service.ChatRelationshipPolicy chatPolicy;


    // ============================================================
    // UPDATE CURRENT USER LOCATION
    // ============================================================

    @Override
    public void updateLocation(
            String username,
            LocationUpdateRequest request
    ) {

        // Validate latitude
        if (request.getLatitude() == null ||
                request.getLatitude() < -90 ||
                request.getLatitude() > 90) {

            throw new IllegalArgumentException(
                    "Invalid latitude"
            );
        }

        // Validate longitude
        if (request.getLongitude() == null ||
                request.getLongitude() < -180 ||
                request.getLongitude() > 180) {

            throw new IllegalArgumentException(
                    "Invalid longitude"
            );
        }

        // Find logged-in user
        User user = userRepository
                .findByUsername(username)
                .orElseThrow(() ->
                        new RuntimeException("User not found")
                );

        // Save location
        user.setLatitude(request.getLatitude());
        user.setLongitude(request.getLongitude());
        user.setGeohash(
                com.linkup.user.utils.GeoHashUtil.encode(request.getLatitude(), request.getLongitude(), 7)
        );

        // Save update time
        user.setLocationUpdatedAt(
                LocalDateTime.now()
        );

        // Save user
        userRepository.save(user);
    }


    // ============================================================
    // GET NEARBY PEOPLE
    // ============================================================



    @Override
    public List<NearbyPersonResponse> getNearbyPeople(
            String username,
            double radiusKm
    ) {

        // Validate radius
        if (radiusKm <= 0) {
            throw new IllegalArgumentException(
                    "Radius must be greater than 0"
            );
        }

        // Find current user
        User currentUser = userRepository
                .findByUsername(username)
                .orElseThrow(() ->
                        new RuntimeException("User not found")
                );
        java.util.Set<Long> connectedUserIds = new java.util.HashSet<>(
                connectionRepository.findConnectedUserIds(
                        currentUser.getId(),
                        ConnectionStatus.ACCEPTED
                ));

        // Check current user's location
        if (currentUser.getLatitude() == null ||
                currentUser.getLongitude() == null) {

            throw new RuntimeException(
                    "Your location is not available. " +
                            "Please update your location first."
            );
        }


        // Bounding-box prefilter in SQL (indexed latitude/longitude), then
        // exact haversine in memory. Cap candidates to protect 512MB RAM.
        double latDelta = radiusKm / 111.32;
        double lngDelta = radiusKm / (111.32 * Math.max(0.01, Math.cos(Math.toRadians(currentUser.getLatitude()))));
        List<User> users = userRepository.findNearbyCandidates(
                Math.max(-90, currentUser.getLatitude() - latDelta),
                Math.min(90, currentUser.getLatitude() + latDelta),
                Math.max(-180, currentUser.getLongitude() - lngDelta),
                Math.min(180, currentUser.getLongitude() + lngDelta),
                org.springframework.data.domain.PageRequest.of(0, 500));


        List<NearbyPersonResponse> nearbyPeople =
                new ArrayList<>();


        // ========================================================
        // CALCULATE DISTANCE FOR EACH USER
        // ========================================================

        var targetIds = users.stream().map(u -> "u:" + u.getPublicId()).toList();
        var hidden = chatPolicy.hiddenTargets("u:" + currentUser.getPublicId(), targetIds);
        var pairKeys = users.stream().map(u -> pairKey(currentUser.getPublicId(), u.getPublicId())).toList();
        var connectionsByPair = new java.util.HashMap<String, com.linkup.user.entity.Connection>();
        if (!pairKeys.isEmpty()) connectionRepository.findByPairKeyIn(pairKeys)
                .forEach(c -> connectionsByPair.put(c.getPairKey(), c));
        for (User user : users) {
            if (hidden.contains("u:" + user.getPublicId()) || !Boolean.TRUE.equals(user.getIsActive())) continue;

            // Don't show current user
            if (user.getId().equals(currentUser.getId())) {
                continue;
            }

            if(connectedUserIds.contains(user.getId())){
                continue;
            }


            // Calculate distance
            double distance = calculateDistance(
                    currentUser.getLatitude(),
                    currentUser.getLongitude(),

                    user.getLatitude(),
                    user.getLongitude()
            );

            String connectionStatus = connectionStatus(
                    connectionsByPair.get(pairKey(currentUser.getPublicId(), user.getPublicId())), currentUser);


            // Check radius
            if (distance <= radiusKm) {

                NearbyPersonResponse response = new NearbyPersonResponse(
                        user.getPublicId(),
                        user.getUsername(),
                        user.getAge(),
                        user.getProfilePhoto(),
                        Math.round(distance * 100.0) / 100.0,
                        user.getPublicOnline(),
                        user.getEmailVerified(),
                        null,
                        connectionStatus
                );

                // Add to result
                nearbyPeople.add(response);
            }
        }


        // ========================================================
        // SORT BY DISTANCE
        // ========================================================

        nearbyPeople.sort(
                (person1, person2) ->
                        Double.compare(
                                person1.getDistanceKm(),
                                person2.getDistanceKm()
                        )
        );


        return nearbyPeople.size() > 100 ? nearbyPeople.subList(0, 100) : nearbyPeople;
    }


    // ============================================================
    // HAVERSINE DISTANCE CALCULATION
    // ============================================================

    private double calculateDistance(
            double latitude1,
            double longitude1,
            double latitude2,
            double longitude2
    ) {

        /*
         * Earth's average radius in kilometers.
         */
        final double EARTH_RADIUS_KM = 6371.0;


        // Difference between latitudes
        double latitudeDistance =
                Math.toRadians(
                        latitude2 - latitude1
                );


        // Difference between longitudes
        double longitudeDistance =
                Math.toRadians(
                        longitude2 - longitude1
                );


        // Haversine formula
        double a =
                Math.sin(latitudeDistance / 2)
                        * Math.sin(latitudeDistance / 2)

                        +

                        Math.cos(
                                Math.toRadians(latitude1)
                        )
                                *
                                Math.cos(
                                        Math.toRadians(latitude2)
                                )
                                *
                                Math.sin(longitudeDistance / 2)
                                *
                                Math.sin(longitudeDistance / 2);


        double c =
                2 * Math.atan2(
                        Math.sqrt(a),
                        Math.sqrt(1 - a)
                );


        // Distance in kilometers
        return EARTH_RADIUS_KM * c;
    }

    private String pairKey(String a, String b) {
        return a.compareTo(b) < 0 ? a + ":" + b : b + ":" + a;
    }

    private String connectionStatus(com.linkup.user.entity.Connection connection, User currentUser) {
        if (connection == null) return "NONE";
        if (connection.getStatus() == ConnectionStatus.ACCEPTED) return "CONNECTED";
        if (connection.getStatus() == ConnectionStatus.PENDING) {
            return connection.getSender().getId().equals(currentUser.getId())
                    ? "REQUEST_SENT" : "REQUEST_RECEIVED";
        }
        return "NONE";
    }
}

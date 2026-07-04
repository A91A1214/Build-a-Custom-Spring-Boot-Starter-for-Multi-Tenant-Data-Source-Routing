package com.example.demo;

import com.example.demo.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public class TenantRoutingIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Test
    public void testTenantRoutingAndDataIsolation() {
        // 1. Create a user for tenant1
        HttpHeaders headers1 = new HttpHeaders();
        headers1.set("X-Tenant-ID", "tenant1");
        headers1.setContentType(MediaType.APPLICATION_JSON);
        User user1 = new User("Tenant One User", "user1@tenant1.com");
        HttpEntity<User> entity1 = new HttpEntity<>(user1, headers1);

        ResponseEntity<User> createResponse1 = restTemplate.postForEntity("/api/users", entity1, User.class);
        assertThat(createResponse1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        User createdUser1 = createResponse1.getBody();
        assertThat(createdUser1).isNotNull();
        assertThat(createdUser1.getId()).isNotNull();
        assertThat(createdUser1.getName()).isEqualTo("Tenant One User");
        assertThat(createdUser1.getEmail()).isEqualTo("user1@tenant1.com");

        // 2. Retrieve single user from tenant1 by id (should return 200 OK)
        HttpEntity<Void> getEntity1 = new HttpEntity<>(headers1);
        ResponseEntity<User> singleResponse1 = restTemplate.exchange(
                "/api/users/" + createdUser1.getId(), HttpMethod.GET, getEntity1, User.class);
        assertThat(singleResponse1.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(singleResponse1.getBody().getName()).isEqualTo("Tenant One User");

        // 3. Retrieve single user from tenant2 by user1's id (should return 404 Not Found since it was saved in tenant1 and tenant2 is empty)
        HttpHeaders headers2 = new HttpHeaders();
        headers2.set("X-Tenant-ID", "tenant2");
        headers2.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Void> getEntity2 = new HttpEntity<>(headers2);
        ResponseEntity<User> singleResponse2 = restTemplate.exchange(
                "/api/users/" + createdUser1.getId(), HttpMethod.GET, getEntity2, User.class);
        assertThat(singleResponse2.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        // 4. Create a user for tenant2 (should get auto-incremented ID)
        User user2 = new User("Tenant Two User", "user2@tenant2.com");
        HttpEntity<User> entity2 = new HttpEntity<>(user2, headers2);
        ResponseEntity<User> createResponse2 = restTemplate.postForEntity("/api/users", entity2, User.class);
        assertThat(createResponse2.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        User createdUser2 = createResponse2.getBody();
        assertThat(createdUser2).isNotNull();
        assertThat(createdUser2.getId()).isNotNull();

        // 5. Retrieve single user from tenant2 by its own id (should return 200 OK)
        ResponseEntity<User> singleResponse3 = restTemplate.exchange(
                "/api/users/" + createdUser2.getId(), HttpMethod.GET, getEntity2, User.class);
        assertThat(singleResponse3.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(singleResponse3.getBody().getName()).isEqualTo("Tenant Two User");

        // 6. List users for tenant1 (should only contain user1)
        ResponseEntity<User[]> listResponse1 = restTemplate.exchange("/api/users", HttpMethod.GET, getEntity1, User[].class);
        assertThat(listResponse1.getStatusCode()).isEqualTo(HttpStatus.OK);
        User[] users1 = listResponse1.getBody();
        assertThat(users1).isNotNull();
        assertThat(users1).hasSize(1);
        assertThat(users1[0].getName()).isEqualTo("Tenant One User");

        // 7. List users for tenant2 (should only contain user2)
        ResponseEntity<User[]> listResponse2 = restTemplate.exchange("/api/users", HttpMethod.GET, getEntity2, User[].class);
        assertThat(listResponse2.getStatusCode()).isEqualTo(HttpStatus.OK);
        User[] users2 = listResponse2.getBody();
        assertThat(users2).isNotNull();
        assertThat(users2).hasSize(1);
        assertThat(users2[0].getName()).isEqualTo("Tenant Two User");
    }

    @Test
    public void testMissingTenantHeader() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        ResponseEntity<Map> response = restTemplate.exchange("/api/users", HttpMethod.GET, entity, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("Bad Request");
        assertThat(response.getBody().get("message")).isEqualTo("X-Tenant-ID header is missing");
    }

    @Test
    public void testInvalidTenantId() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Tenant-ID", "unknown_tenant");
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Void> entity = new HttpEntity<>(headers);

        ResponseEntity<Map> response = restTemplate.exchange("/api/users", HttpMethod.GET, entity, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().get("error")).isEqualTo("Not Found");
        assertThat(response.getBody().get("message")).isEqualTo("Tenant not found: unknown_tenant");
    }
}

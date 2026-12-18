/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.acme.langchain4j.content.retriever;

import java.util.concurrent.TimeUnit;

import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTestResource(OllamaTestResource.class)
@QuarkusTest
class ContentRetrieverTest {

    static final String QUESTION = "My shoes have not arrived yet. What can I do?";
    static final String DELAY_POLICY = "may cancel it for a full refund";

    @Test
    void promptHoldsTheCallersOrdersAndThePolicy() {
        String prompt = awaitPreview("c-42");
        assertTrue(prompt.contains("order_id: A-1001") && prompt.contains("status: delayed"),
                "the prompt must contain the caller's orders, got: " + prompt);
        assertTrue(prompt.contains("camel_retrieval_source: orders"), "the orders must be cited, got: " + prompt);
        assertTrue(prompt.contains("camel_retrieval_source: policies"), "the policies must be cited, got: " + prompt);
        assertFalse(prompt.contains("B-2001"), "another customer's order must not be retrieved, got: " + prompt);
    }

    @Test
    void anotherCustomerSeesOnlyTheirOrders() {
        String prompt = awaitPreview("c-7");
        assertTrue(prompt.contains("order_id: B-2001"), "the prompt must contain the caller's order, got: " + prompt);
        assertFalse(prompt.contains("A-1001"), "another customer's order must not be retrieved, got: " + prompt);
    }

    @Test
    void assistantAnswersFromTheOrdersAndThePolicy() {
        awaitPreview("c-42");
        String answer = RestAssured.given()
                .header("X-Customer-Id", "c-42")
                .queryParam("q", QUESTION)
                .get("/chat")
                .then().statusCode(200)
                .extract().asString();
        // the fake model answers correctly only when both the order and the policy were in the request
        assertTrue(answer.contains("A-1001"), "the answer must come from the order and the policy, got: " + answer);
    }

    @Test
    void customerIsRequired() {
        RestAssured.given()
                .queryParam("q", QUESTION)
                .get("/chat")
                .then().statusCode(400);
    }

    /** Ingestion runs in the background after startup: wait until the delay policy is retrieved too. */
    static String awaitPreview(String customerId) {
        return await().atMost(3, TimeUnit.MINUTES).pollInterval(1, TimeUnit.SECONDS)
                .until(() -> RestAssured.given()
                        .header("X-Customer-Id", customerId)
                        .queryParam("q", QUESTION)
                        .get("/chat/preview")
                        .then().statusCode(200)
                        .extract().asString(),
                        prompt -> prompt.contains(DELAY_POLICY));
    }
}

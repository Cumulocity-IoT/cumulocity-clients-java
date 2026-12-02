package com.cumulocity.rest.representation.user;

import org.junit.jupiter.api.Test;

import static com.cumulocity.model.JSONBase.getJSONParser;
import static com.cumulocity.model.idtype.GId.asGId;
import static org.assertj.core.api.Assertions.assertThat;

class CurrentUserRepresentationTest {

    @Test
    void readsDeviceManagedObjectId() {
        String json = "{\"userName\":\"device_abc\",\"deviceManagedObjectId\":\"12345\"}";

        CurrentUserRepresentation user = getJSONParser().parse(CurrentUserRepresentation.class, json);

        assertThat(user.getDeviceManagedObjectId()).isEqualTo(asGId("12345"));
    }

    @Test
    void writesDeviceManagedObjectId() {
        CurrentUserRepresentation user = new CurrentUserRepresentation();
        user.setDeviceManagedObjectId(asGId("12345"));

        assertThat(user.toJSON()).contains("\"deviceManagedObjectId\":\"12345\"");
    }
}

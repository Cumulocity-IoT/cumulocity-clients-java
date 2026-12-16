package com.cumulocity.sdk.client.notification2.internal;

import com.cumulocity.rest.representation.reliable.notification.NotificationSubscriptionRepresentation;
import com.cumulocity.sdk.client.PlatformImpl;
import com.cumulocity.sdk.client.messaging.notifications.*;
import com.cumulocity.sdk.client.notification2.DeviceContextTargetApi;
import com.cumulocity.sdk.client.notification2.NotificationListener;
import com.cumulocity.sdk.client.notification2.Subscription;
import com.cumulocity.sdk.client.notification2.TenantContextTargetApi;
import com.cumulocity.sdk.client.notification2.config.Notifications2Properties;
import com.cumulocity.sdk.client.notification2.exception.Notifications2NotEnabledException;
import com.cumulocity.sdk.client.notification2.exception.Notifications2SubscriptionAlreadyEstablishedException;
import org.assertj.core.util.Lists;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static com.cumulocity.sdk.client.notification2.internal.Notifications2ApiImpl.CONTEXT_DEVICE;
import static com.cumulocity.sdk.client.notification2.internal.Notifications2ApiImpl.CONTEXT_TENANT;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class Notifications2ApiImplTest {
    public static final String WS_URL = "ws://localhost:7711";
    private final PlatformImpl platform = mock(PlatformImpl.class);
    private final WebSocketClient client = mock(WebSocketClient.class);
    private final NotificationSubscriptionApi notificationSubscriptionApi = mock(NotificationSubscriptionApi.class);
    private final NotificationListener listener = mock(NotificationListener.class);
    private Notifications2ApiImpl api;
    private final NotificationSubscriptionCollection notificationSubscriptionCollection = mock(NotificationSubscriptionCollection.class);
    private final PagedNotificationSubscriptionCollectionRepresentation pagedRep = mock(PagedNotificationSubscriptionCollectionRepresentation.class);
    private final ArgumentCaptor<NotificationSubscriptionRepresentation> subscriptionCaptor = ArgumentCaptor.forClass(NotificationSubscriptionRepresentation.class);
    private final ArgumentCaptor<NotificationSubscriptionFilter> filterCaptor = ArgumentCaptor.forClass(NotificationSubscriptionFilter.class);


    @BeforeEach
    public void setupMocks() {
        when(platform.getNotifications2()).thenReturn(new Notifications2Properties().withWebsocketUrl(WS_URL));
        when(platform.getTenantId()).thenReturn("Tenant1");
        when(platform.getNotificationSubscriptionApi()).thenReturn(notificationSubscriptionApi);
        when(notificationSubscriptionApi.getSubscriptionsByFilter(any())).thenReturn(notificationSubscriptionCollection);
        when(notificationSubscriptionCollection.get()).thenReturn(pagedRep);
        when(pagedRep.getSubscriptions()).thenReturn(Collections.emptyList());
        initApiWithMocks();
    }

    private void initApiWithMocks() {
        api = new Notifications2ApiImpl(platform.getNotifications2(), "tenant1", platform, new WebSocketClientRegistry());
        api.setClientFactoryFunction((sub, lis) -> client);
    }

    @Test
    public void testParametersNotSet() {
        // given
        when(platform.getNotifications2()).thenReturn(new Notifications2Properties());
        initApiWithMocks();

        // when/then
        Assertions.assertThrows(Notifications2NotEnabledException.class,
                () -> api.subscribe(Mockito.mock(Subscription.class), listener));

        Assertions.assertThrows(Notifications2NotEnabledException.class,
                () -> api.disconnect(mock(Subscription.ID.class), anyBoolean()));

    }

    @Test
    public void testTenantSubscriptionWhenSubscriptionDoesntExist() {
        // when
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withTenantContextTargetApis(TenantContextTargetApi.EVENTS)
                .withTenantId("tenant1").withTypeFilter("c8y_test").build();
        api.subscribe(subscription, listener);

        // then
        verify(notificationSubscriptionApi).subscribe(subscriptionCaptor.capture());
        verify(pagedRep).getSubscriptions();
        verify(client).start();

        NotificationSubscriptionRepresentation sub = subscriptionCaptor.getValue();
        assertEquals("test", sub.getSubscription());
        assertTrue(sub.getSubscriptionFilter().getApis().contains(TenantContextTargetApi.EVENTS.getTarget()));
        assertTrue(sub.isNonPersistent());
        assertEquals(CONTEXT_TENANT, sub.getContext());
        assertNull(sub.getSource());
        assertEquals("c8y_test", sub.getSubscriptionFilter().getTypeFilter());
    }

    @Test
    public void testDeviceSubscriptionWhenSubscriptionDoesntExist() {
        // when
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withDeviceContextTargetApis("dev1", DeviceContextTargetApi.OPERATIONS)
                .withTenantId("tenant1").build();
        api.subscribe(subscription, listener);

        // then
        verify(notificationSubscriptionApi).subscribe(subscriptionCaptor.capture());
        verify(pagedRep).getSubscriptions();
        verify(client).start();
        NotificationSubscriptionRepresentation sub = subscriptionCaptor.getValue();
        assertEquals("test", sub.getSubscription());
        assertTrue(sub.getSubscriptionFilter().getApis().contains(DeviceContextTargetApi.OPERATIONS.getTarget()));
        assertEquals(CONTEXT_DEVICE, sub.getContext());
        assertEquals("dev1", sub.getSource().getId().getValue());
        assertTrue(sub.isNonPersistent());
        assertNull(sub.getSubscriptionFilter().getTypeFilter());
    }

    @Test
    public void testSubscriptionWhenPlatformObjectAlreadyExists() {
        // given
        when(pagedRep.getSubscriptions()).thenReturn(Lists.list(mock(NotificationSubscriptionRepresentation.class)));

        // when
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withDeviceContextTargetApis("dev1", DeviceContextTargetApi.OPERATIONS)
                .withTenantId("tenant1").build();
        api.subscribe(subscription, listener);

        // then
        verify(notificationSubscriptionApi, times(0)).subscribe(any());
        verify(client).start();
    }

    @Test
    public void testSubscriptionWhenClientIsAlreadyRunning() {
        // given
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withDeviceContextTargetApis("dev1", DeviceContextTargetApi.OPERATIONS)
                .withTenantId("tenant1").build();
        api.subscribe(subscription, listener);
        when(client.isRunning()).thenReturn(true);

        // when
        Assertions.assertThrows(Notifications2SubscriptionAlreadyEstablishedException.class,
                () -> api.subscribe(subscription, listener));

        // then
        verify(notificationSubscriptionApi, times(1)).subscribe(any());
        verify(pagedRep, times(1)).getSubscriptions();
        verify(client, times(1)).start();
    }

    @Test
    public void testSubscriptionWhenClientIsRunningForAnotherApiInstanceSharingTheRegistry() {
        // given
        WebSocketClientRegistry sharedClients = new WebSocketClientRegistry();
        Subscription subscription = tenantSubscription("tenant1");
        apiSharing(sharedClients, "tenant1", client).subscribe(subscription, listener);
        when(client.isRunning()).thenReturn(true);
        WebSocketClient secondClient = mock(WebSocketClient.class);
        Notifications2ApiImpl apiAfterScopeExpiry = apiSharing(sharedClients, "tenant1", secondClient);

        // when
        Assertions.assertThrows(Notifications2SubscriptionAlreadyEstablishedException.class,
                () -> apiAfterScopeExpiry.subscribe(subscription, listener));

        // then
        verify(secondClient, never()).start();
        verify(client, never()).stop(anyBoolean());
    }

    @Test
    public void testDisconnectStopsClientStartedByAnotherApiInstanceSharingTheRegistry() {
        // given
        WebSocketClientRegistry sharedClients = new WebSocketClientRegistry();
        Subscription subscription = tenantSubscription("tenant1");
        apiSharing(sharedClients, "tenant1", client).subscribe(subscription, listener);

        // when
        apiSharing(sharedClients, "tenant1", mock(WebSocketClient.class)).disconnect(subscription.getId(), true);

        // then
        verify(client).stop(true);
    }

    @Test
    public void testApiInstancesWithSeparateRegistriesDoNotShareClients() {
        // given
        Subscription subscription = tenantSubscription("tenant1");
        api.subscribe(subscription, listener);
        WebSocketClient secondClient = mock(WebSocketClient.class);
        Notifications2ApiImpl separateApi = apiSharing(new WebSocketClientRegistry(), "tenant1", secondClient);

        // when
        separateApi.subscribe(subscription, listener);

        // then
        verify(secondClient).start();
        verify(client, never()).stop(anyBoolean());
    }

    @Test
    public void testSharedRegistryKeepsTenantsApart() {
        // given
        WebSocketClientRegistry sharedClients = new WebSocketClientRegistry();
        WebSocketClient otherTenantClient = mock(WebSocketClient.class);
        apiSharing(sharedClients, "tenant1", client).subscribe(tenantSubscription("tenant1"), listener);
        when(client.isRunning()).thenReturn(true);
        Notifications2ApiImpl otherTenantApi = apiSharing(sharedClients, "tenant2", otherTenantClient);

        // when
        otherTenantApi.subscribe(tenantSubscription("tenant2"), listener);
        otherTenantApi.disconnect(tenantSubscription("tenant2").getId(), false);

        // then
        verify(otherTenantClient).start();
        verify(otherTenantClient).stop(false);
        verify(client, never()).stop(anyBoolean());
    }

    @Test
    public void testSubscriptionStopsReplacedClientThatIsNotConnectedYet() {
        // given
        Subscription subscription = tenantSubscription("tenant1");
        api.subscribe(subscription, listener);
        when(client.isRunning()).thenReturn(false);
        WebSocketClient secondClient = mock(WebSocketClient.class);
        api.setClientFactoryFunction((sub, lis) -> secondClient);

        // when
        api.subscribe(subscription, listener);

        // then
        verify(client).stop(false);
        verify(secondClient).start();

        // when
        api.disconnect(subscription.getId(), false);

        // then
        verify(secondClient).stop(false);
        verify(client, times(1)).stop(anyBoolean());
    }

    @Test
    public void testDisconnectWithoutClientDoesNothing() {
        api.disconnect(new Subscription.ID("test", "mySubscriber"), true);

        verify(client, never()).stop(anyBoolean());
    }

    @Test
    public void testInstancesCreatedWithoutRegistryShareTheirClients() {
        // given
        Subscription subscription = tenantSubscription("tenant1");
        Notifications2ApiImpl firstApi = new Notifications2ApiImpl(platform.getNotifications2(), "tenant1", platform);
        firstApi.setClientFactoryFunction((sub, lis) -> client);
        firstApi.subscribe(subscription, listener);

        // when
        new Notifications2ApiImpl(platform.getNotifications2(), "tenant1", platform).disconnect(subscription.getId(), true);

        // then
        verify(client).stop(true);
    }

    @Test
    public void testClientsOfDifferentWebsocketUrlsAreKeptApart() {
        // given
        WebSocketClientRegistry sharedClients = new WebSocketClientRegistry();
        Subscription subscription = tenantSubscription("tenant1");
        apiSharing(sharedClients, "tenant1", client).subscribe(subscription, listener);
        when(client.isRunning()).thenReturn(true);
        WebSocketClient otherUrlClient = mock(WebSocketClient.class);
        Notifications2ApiImpl otherUrlApi = new Notifications2ApiImpl(
                new Notifications2Properties().withWebsocketUrl("ws://other-host"), "tenant1", platform, sharedClients);
        otherUrlApi.setClientFactoryFunction((sub, lis) -> otherUrlClient);

        // when
        otherUrlApi.subscribe(subscription, listener);

        // then
        verify(otherUrlClient).start();
        verify(client, never()).stop(anyBoolean());
    }

    private Notifications2ApiImpl apiSharing(WebSocketClientRegistry clients, String tenantId, WebSocketClient createdClient) {
        Notifications2ApiImpl sharingApi = new Notifications2ApiImpl(platform.getNotifications2(), tenantId, platform, clients);
        sharingApi.setClientFactoryFunction((sub, lis) -> createdClient);
        return sharingApi;
    }

    private Subscription tenantSubscription(String tenantId) {
        return Subscription.Builder.get().withId("test", "mySubscriber")
                .withTenantContextTargetApis(TenantContextTargetApi.EVENTS).withTenantId(tenantId).build();
    }

    @Test
    public void testUnsubscribeFromDeviceTarget() {
        // given
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withDeviceContextTargetApis("dev1", DeviceContextTargetApi.OPERATIONS)
                .withTenantId("tenant1").build();
        api.subscribe(subscription, listener);
        when(pagedRep.getSubscriptions()).thenReturn(Lists.list(mock(NotificationSubscriptionRepresentation.class)));

        verify(client, times(0)).stop(false);

        // when
        api.disconnect(subscription.getId(), false);

        // then
        verify(client, times(1)).stop(false);
    }

    @Test
    public void testUnsubscribeFromTenantTarget() {
        // given
        Subscription subscription = Subscription.Builder.get().withId("test", "mySubscriber").withTenantContextTargetApis(TenantContextTargetApi.EVENTS)
                .withTenantId("tenant1").build();
        api.subscribe(subscription, listener);
        when(pagedRep.getSubscriptions()).thenReturn(Lists.list(mock(NotificationSubscriptionRepresentation.class)));

        verify(client, times(0)).stop(true);

        // when
        api.disconnect(subscription.getId(), true);

        // then
        verify(client, times(1)).stop(true);
    }

    @Test
    public void testCreateTenantSubscription() {
        Subscription subscription = Subscription.Builder.get().withId("mySub", "mySubscriber")
                .withTenantContextTargetApis(TenantContextTargetApi.OPERATIONS).withTenantId("tenant1").build();
        api.createSubscription(subscription);

        verify(notificationSubscriptionApi).subscribe(subscriptionCaptor.capture());
        NotificationSubscriptionRepresentation sub = subscriptionCaptor.getValue();
        assertNotNull(sub);
        assertEquals("mySub", sub.getSubscription());
        assertNull(sub.getSource());
        assertEquals(CONTEXT_TENANT, sub.getContext());
        assertTrue(sub.getSubscriptionFilter().getApis().contains("operations"));
        assertEquals(1, sub.getSubscriptionFilter().getApis().size());
    }

    @Test
    public void testCreateDeviceSubscription() {
        Subscription subscription = Subscription.Builder.get().withId("mySub", "mySubscriber")
                .withDeviceContextTargetApis("dev1", DeviceContextTargetApi.OPERATIONS).withTenantId("tenant1").build();
        api.createSubscription(subscription);

        verify(notificationSubscriptionApi).subscribe(subscriptionCaptor.capture());
        NotificationSubscriptionRepresentation sub = subscriptionCaptor.getValue();
        assertNotNull(sub);
        assertEquals("mySub", sub.getSubscription());
        assertEquals("dev1", sub.getSource().getId().getValue());
        assertEquals(CONTEXT_DEVICE, sub.getContext());
        assertTrue(sub.getSubscriptionFilter().getApis().contains("operations"));
        assertEquals(1, sub.getSubscriptionFilter().getApis().size());
    }

    @Test
    public void testSimpleFind() {
        // given
        NotificationSubscriptionRepresentation sub = mock(NotificationSubscriptionRepresentation.class);
        when(pagedRep.getSubscriptions()).thenReturn(Lists.list(sub));

        // when
        boolean result = api.subscriptionExists("test");

        // then
        verify(notificationSubscriptionApi).getSubscriptionsByFilter(filterCaptor.capture());
        assertEquals("test", filterCaptor.getValue().getSubscription());
        assertTrue(result);
    }

    @Test
    public void testDeleteExistingSubscription() {
        NotificationSubscriptionRepresentation sub = mock(NotificationSubscriptionRepresentation.class);
        when(pagedRep.getSubscriptions()).thenReturn(Lists.list(sub));

        api.delete(new Subscription.ID("name", "subscriber"));

        verify(notificationSubscriptionApi).delete(subscriptionCaptor.capture());
        NotificationSubscriptionRepresentation s = subscriptionCaptor.getValue();
        assertEquals(sub, s);
    }

    @Test
    public void testDeleteNonExistingSubscription() {
        when(pagedRep.getSubscriptions()).thenReturn(Collections.emptyList());
        api.delete(new Subscription.ID("name", "subscriber"));
        verify(notificationSubscriptionApi, times(0)).delete(any());
    }
}

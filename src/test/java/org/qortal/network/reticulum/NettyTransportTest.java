package org.qortal.network.reticulum;

import io.netty.channel.Channel;
import io.netty.channel.epoll.Epoll;
import io.netty.channel.epoll.EpollChannelOption;
import io.netty.channel.epoll.EpollSocketChannel;
import io.netty.util.Version;
import io.reticulum.interfaces.backbone.BackboneClientInterface;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * grpc-netty and the Reticulum library ask for different Netty versions. When Maven mixed them,
 * epoll could not load and Backbone connections silently fell back to NIO, which has no
 * TCP_USER_TIMEOUT: a gateway connection that died in use was noticed only after 15 minutes.
 */
@Timeout(30)
class NettyTransportTest {

    @Test
    void allNettyModulesHaveTheSameVersion() {
        Map<String, String> versions = new TreeMap<>();
        Version.identify().forEach((module, version) -> versions.put(module, version.artifactVersion()));

        assertFalse(versions.isEmpty());
        Set<String> distinct = new TreeSet<>(versions.values());
        assertEquals(1, distinct.size(), "netty.version in pom.xml must match the Reticulum library: " + versions);
    }

    private static void assumeEpollIsBundled() {
        String arch = System.getProperty("os.arch");
        assumeTrue(System.getProperty("os.name").equals("Linux")
                && (arch.equals("amd64") || arch.equals("aarch64")), "epoll is only bundled for Linux");
    }

    @Test
    void epollIsAvailableOnLinux() {
        assumeEpollIsBundled();
        Epoll.ensureAvailability();
    }

    @Test
    void backboneConnectionUsesEpollWithTheUserTimeout() throws Exception {
        assumeEpollIsBundled();
        try (ServerSocket gateway = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            BackboneClientInterface client = new BackboneClientInterface();
            client.setInterfaceName("gateway");
            client.setTargetHost("127.0.0.1");
            client.setTargetPort(gateway.getLocalPort());
            client.launch();
            try {
                Channel channel;
                while ((channel = client.currentChannel()) == null)
                    Thread.sleep(10);

                assertInstanceOf(EpollSocketChannel.class, channel);
                assertEquals(24_000, channel.config().getOption(EpollChannelOption.TCP_USER_TIMEOUT));
            } finally {
                client.detach();
            }
        }
    }
}

/*
 * The contents of this file are subject to the terms of the Common Development and
 * Distribution License (the License). You may not use this file except in compliance with the
 * License.
 *
 * You can obtain a copy of the License at legal/CDDLv1.0.txt. See the License for the
 * specific language governing permission and limitations under the License.
 *
 * When distributing Covered Software, include this CDDL Header Notice in each file and include
 * the License file at legal/CDDLv1.0.txt. If applicable, add the following below the CDDL
 * Header, with the fields enclosed by brackets [] replaced by your own identifying
 * information: "Portions copyright [year] [name of copyright owner]".
 *
 * Copyrighted 2015 Intellectual Reserve, Inc (IRI)
 * Portions Copyrighted 2024-2026 Ping Identity Corporation
 */

package org.forgerock.openam.radius.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.util.Arrays;

import org.forgerock.openam.radius.common.packet.NASIPAddressAttribute;
import org.forgerock.openam.radius.common.packet.NASPortAttribute;
import org.junit.jupiter.api.Test;

/**
 * Tests for {@link PacketFactory}.
 */
public class PacketFactoryTest {

    /**
     * The rfc 2865 section 7.1 example packet with declared length 0x38 (56 octets).
     */
    private static final String RFC_EXAMPLE_PACKET = "01 00 00 38 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
            + "98 f4 22 7a 01 06 6e 65 6d 6f 02 12 0d be 70 8d" + "93 d4 13 ce 31 96 e4 3f 78 2a 0a ee 04 06 c0 a8"
            + "01 10 05 06 00 00 00 03";

    /**
     * The {@link #RFC_EXAMPLE_PACKET} followed by a trailing User-Name attribute of "hack" lying beyond the
     * declared length, outside the span covered by the packet's integrity checks.
     */
    private static final String PACKET_WITH_TRAILING_ATTRIBUTE = RFC_EXAMPLE_PACKET + " 01 06 68 61 63 6b";

    /**
     * Test to ensure conformity with <a href="https://tools.ietf.org/html/rfc2865#section-7.1">IETF RFC 2865 section
     * 7.1</a>
     */
    @Test
    void testRfc2865Sec7dot1Example() throws UnknownHostException {
        final String hex = "01 00 00 38 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
                + "98 f4 22 7a 01 06 6e 65 6d 6f 02 12 0d be 70 8d" + "93 d4 13 ce 31 96 e4 3f 78 2a 0a ee 04 06 c0 a8"
                + "01 10 05 06 00 00 00 03";

        final ByteBuffer bfr = Utils.toBuffer(hex);
        dumpBfr(bfr);
        final Packet pkt = PacketFactory.toPacket(bfr);
        assertThat(pkt).isNotNull();
        assertThat(pkt.getAuthenticator()).isNotNull().describedAs("authenticator should be defined");
        assertThat(pkt.getType()).isEqualTo(PacketType.ACCESS_REQUEST).describedAs("Incorrect type code");
        assertThat(pkt.getIdentifier()).isEqualTo((short) 0).describedAs("packet identifier should have been 0");
        assertThat(pkt.getAttributeSet().size()).isEqualTo(4).describedAs("packet attributes contained");

        assertThat(pkt.getAttributeAt(0)).isInstanceOf(UserNameAttribute.class).describedAs("0 attribute");
        assertThat(((UserNameAttribute) pkt.getAttributeAt(0)).getName()).isEqualTo("nemo").describedAs("user name");

        assertThat(pkt.getAttributeAt(1)).isInstanceOf(UserPasswordAttribute.class).describedAs("1 attribute");

        assertThat(pkt.getAttributeAt(2)).isInstanceOf(NASIPAddressAttribute.class).describedAs("2 attribute");
        assertThat(((NASIPAddressAttribute) pkt.getAttributeAt(2)).getIpAddress())
                .isEqualTo(InetAddress.getByAddress(new byte[] { (byte) 192, (byte) 168, 1, 16 }))
                .describedAs("NAS IP address");

        assertThat(pkt.getAttributeAt(3)).isInstanceOf(NASPortAttribute.class).describedAs("3 attribute");
        assertThat(((NASPortAttribute) pkt.getAttributeAt(3)).getPort()).isEqualTo(3).describedAs("NAS port");

    }

    /**
     * Test that with declared length enforcement, octets trailing the declared packet length field are ignored as
     * padding per <a href="https://tools.ietf.org/html/rfc2865#section-3">IETF RFC 2865 section 3</a>, rather than
     * parsed as attributes, since they are not covered by the packet's integrity checks.
     */
    @Test
    void testOctetsBeyondDeclaredLengthAreIgnoredWhenEnforcing() {
        final ByteBuffer bfr = Utils.toBuffer(PACKET_WITH_TRAILING_ATTRIBUTE);
        final Packet pkt = PacketFactory.toPacket(bfr, true);
        assertThat(pkt).isNotNull();
        assertThat(pkt.getAttributeSet().size())
                .describedAs("attributes beyond the declared packet length should be ignored")
                .isEqualTo(4);
        assertThat(((UserNameAttribute) pkt.getAttributeAt(0)).getName()).isEqualTo("nemo");
    }

    /**
     * Test that without declared length enforcement, legacy behaviour is preserved exactly: octets trailing the
     * declared packet length field are still parsed as attributes.
     */
    @Test
    void testOctetsBeyondDeclaredLengthAreParsedWhenNotEnforcing() {
        final ByteBuffer bfr = Utils.toBuffer(PACKET_WITH_TRAILING_ATTRIBUTE);
        final Packet pkt = PacketFactory.toPacket(bfr);
        assertThat(pkt).isNotNull();
        assertThat(pkt.getAttributeSet().size())
                .describedAs("legacy parsing reads attributes to the end of the received octets")
                .isEqualTo(5);
        assertThat(((UserNameAttribute) pkt.getAttributeAt(4)).getName()).isEqualTo("hack");
    }

    /**
     * Test that with declared length enforcement, a packet whose declared length exceeds the received octets is
     * discarded per <a href="https://tools.ietf.org/html/rfc2865#section-3">IETF RFC 2865 section 3</a>.
     */
    @Test
    void testDeclaredLengthBeyondReceivedOctetsDiscardsWhenEnforcing() {
        // the example packet truncated by its final six-octet attribute: declared 56, received 50
        final String truncated = "01 00 00 38 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
                + "98 f4 22 7a 01 06 6e 65 6d 6f 02 12 0d be 70 8d" + "93 d4 13 ce 31 96 e4 3f 78 2a 0a ee 04 06 c0 a8"
                + "01 10";
        final ByteBuffer bfr = Utils.toBuffer(truncated);
        assertThat(PacketFactory.toPacket(bfr, true)).isNull();
    }

    /**
     * Test that with declared length enforcement, a packet whose declared length is shorter than the 20 octet
     * packet header is discarded cleanly rather than failing while reading the authenticator.
     */
    @Test
    void testDeclaredLengthBelowMinimumDiscardsCleanlyWhenEnforcing() {
        final String underLength = "01 00 00 04 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
                + "98 f4 22 7a 01 06 6e 65 6d 6f";
        final ByteBuffer bfr = Utils.toBuffer(underLength);
        assertThat(PacketFactory.toPacket(bfr, true)).isNull();
    }

    /**
     * Test that with declared length enforcement, a datagram with fewer than the 20 octet minimum packet length
     * is discarded cleanly via the early guard, rather than throwing BufferUnderflowException on header reads.
     */
    @Test
    void testUnderMinimumDatagramDiscardsCleanlyWhenEnforcing() {
        // a 3-byte datagram: too short to read even the 4-byte header
        final String shortDatagram = "01 00 00";
        final ByteBuffer bfr = Utils.toBuffer(shortDatagram);
        assertThat(PacketFactory.toPacket(bfr, true)).isNull();
    }

    /**
     * Test that the byte array overload discards packets whose declared length field is outside the valid range of
     * the 20 octet header to the received octets, rather than failing on buffer bounds.
     */
    @Test
    void testByteArrayOverloadDiscardsMalformedDeclaredLength() {
        // declared length 0xFF38 (65336) far exceeds the received octets
        final byte[] overDeclared = Utils.toBuffer("01 00 ff 38 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
                + "98 f4 22 7a 01 06 6e 65 6d 6f").array();
        assertThat(PacketFactory.toPacket(overDeclared)).isNull();

        // declared length 4 is below the 20 octet minimum
        final byte[] underDeclared = Utils.toBuffer("01 00 00 04 0f 40 3f 94 73 97 80 57 bd 83 d5 cb"
                + "98 f4 22 7a 01 06 6e 65 6d 6f").array();
        assertThat(PacketFactory.toPacket(underDeclared)).isNull();

        // fewer received octets than a packet header
        final byte[] shortDatagram = Utils.toBuffer("01 00 00").array();
        assertThat(PacketFactory.toPacket(shortDatagram)).isNull();
    }

    /**
     * Test that a receive-buffer style array — packet octets followed by zero padding — parses only the packet,
     * with the padding neither parsed nor able to widen the declared-length guard: the guard compares against the
     * array the caller trimmed to the received octets, so a caller following the {@link PacketFactory#toPacket(byte[])}
     * Javadoc contract gets padding ignored rather than parsed.
     */
    @Test
    void testByteArrayOverloadIgnoresZeroPaddingBeyondReceivedOctets() {
        final byte[] received = Utils.toBuffer(RFC_EXAMPLE_PACKET).array();
        final byte[] paddedBuffer = Arrays.copyOf(received, 4096);
        final Packet pkt = PacketFactory.toPacket(paddedBuffer);
        assertThat(pkt).isNotNull();
        assertThat(pkt.getAttributeSet().size())
                .describedAs("padding beyond the received octets must not be parsed as attributes")
                .isEqualTo(4);
        assertThat(((UserNameAttribute) pkt.getAttributeAt(0)).getName()).isEqualTo("nemo");
    }

    /**
     * Test that the byte array overload still parses a well-formed packet, including one with trailing octets
     * beyond the declared length (which it has always trimmed).
     */
    @Test
    void testByteArrayOverloadParsesWellFormedPacket() {
        final byte[] octets = Utils.toBuffer(PACKET_WITH_TRAILING_ATTRIBUTE).array();
        final Packet pkt = PacketFactory.toPacket(octets);
        assertThat(pkt).isNotNull();
        assertThat(pkt.getAttributeSet().size())
                .describedAs("the byte array overload has always trimmed to the declared length")
                .isEqualTo(4);
    }

    /**
     * Test username attribute reading
     */
    @Test
    void testUserNameAtt() {
        final String hex = "01 06 6e 65 6d 6f";
        final ByteBuffer bfr = Utils.toBuffer(hex);
        final Attribute att = PacketFactory.nextAttribute(bfr);
        assertThat(att).isNotNull();
        assertThat(att).isInstanceOf(UserNameAttribute.class).describedAs("wrong attribute class instantiated");
        final UserNameAttribute una = (UserNameAttribute) att;
        assertThat(una.getName()).isEqualTo("nemo");
    }

    /**
     * dumps to std out in sets of 16 hex bytes separated by spaces and prefixed with '0' for bytes having value less
     * than 0x10. The buffer is returned as was meaning ready to read from the same point as when it was passed to this
     * method.
     */
    private void dumpBfr(ByteBuffer bfr) {
        System.out.println("Packet contents: ");

        bfr.mark();
        int i = 0;

        while (bfr.hasRemaining()) {
            if (i == 16) {
                System.out.println();
                i = 0;
            }
            i++;
            final byte b = bfr.get();
            final int j = (b) & 0xFF; // trim off sign-extending bits
            String bt = Integer.toHexString(j);
            if (bt.length() == 1) { // prefix single chars with '0'
                bt = "0" + bt;
            }

            System.out.print(bt + " ");

        }
        bfr.reset();
        System.out.println();
    }
}

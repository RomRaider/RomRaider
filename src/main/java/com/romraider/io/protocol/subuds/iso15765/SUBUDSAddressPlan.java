/*
 * RomRaider Open-Source Tuning, Logging and Reflashing
 * Copyright (C) 2006-2026 RomRaider.com
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program; if not, write to the Free Software Foundation, Inc.,
 * 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301 USA.
 */

package com.romraider.io.protocol.subuds.iso15765;

import static com.romraider.util.ParamChecker.checkNotNullOrEmpty;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.TreeSet;

import com.romraider.logger.ecu.comms.query.EcuQuery;
import com.romraider.logger.ecu.comms.query.EcuQueryData;
import com.romraider.logger.ecu.exception.UnsupportedProtocolException;
import com.romraider.util.ResourceUtil;

/**
 * Packs the queries' RAM bytes into address ranges and dynamic identifiers
 * (from F300: 20 on most ECUs, F300-F313, fewer where the protocol id's ECUs
 * accept fewer, see SUBUDSLoggerProtocol) within the ECU limits: 10 ranges per identifier, 100 bytes per
 * range, 0x3FE bytes per identifier, a reply of at most 0xFFF bytes. Which
 * addresses can be logged is left to the ECU: it refuses a range outside its
 * RAM windows (NRC 0x31), and the connection reports the parameters of that
 * identifier. A 3-byte address with the top bit set gets 0xFF as its high byte
 * (0xF8CD54 -> 0xFFF8CD54), as in the NCS protocol.
 */
public final class SUBUDSAddressPlan {
    private static final ResourceBundle rb = new ResourceUtil().getBundle(
            SUBUDSAddressPlan.class.getName());
    public static final int FIRST_DID = 0xF300;
    public static final int MAX_DIDS = 20;
    public static final int MAX_RANGES_PER_DID = 10;
    public static final int MAX_RANGE_LENGTH = 100;
    public static final int MAX_DID_BYTES = 0x3FE;
    public static final int MAX_REPLY_BYTES = 0xFFF;
    /** Bytes between two needed bytes that are read anyway to keep them in one range. */
    public static final int MERGE_GAP = 2;

    private final int[] dids;
    private final List<List<long[]>> ranges;           // per identifier: {start, length}
    private final Map<String, int[]> positions;        // query hex -> offset of each byte in the reply
    private final List<List<String>> names;            // per identifier: the parameters it carries
    private final int replyLength;                     // 0x62 + (DID + data) per identifier

    private SUBUDSAddressPlan(int[] dids, List<List<long[]>> ranges,
            Map<String, int[]> positions, List<List<String>> names, int replyLength) {
        this.dids = dids;
        this.ranges = ranges;
        this.positions = positions;
        this.names = names;
        this.replyLength = replyLength;
    }

    public static SUBUDSAddressPlan build(Collection<EcuQuery> queries) {
        return build(queries, MAX_DIDS);
    }

    /** As build(queries), with at most maxDids identifiers (from F300). */
    public static SUBUDSAddressPlan build(Collection<EcuQuery> queries, int maxDids) {
        checkNotNullOrEmpty(queries, "queries");
        if (maxDids < 1 || maxDids > MAX_DIDS) {
            throw new IllegalArgumentException("maxDids " + maxDids);
        }
        final Map<String, long[]> queryBytes = new LinkedHashMap<String, long[]>();
        final Map<String, String> queryNames = new HashMap<String, String>();
        final TreeSet<Long> needed = new TreeSet<Long>();
        for (EcuQuery query : queries) {
            if (queryBytes.containsKey(query.getHex())) {
                continue;
            }
            final long[] bytes = byteAddresses(query);
            for (long b : bytes) {
                needed.add(b);
            }
            queryBytes.put(query.getHex(), bytes);
            queryNames.put(query.getHex(), query.getLoggerData().getName());
        }

        // merge the needed bytes into ranges
        final List<long[]> merged = new ArrayList<long[]>();
        long[] current = null;
        for (long b : needed) {
            if (current != null && b - (current[0] + current[1]) <= MERGE_GAP
                    && b - current[0] + 1 <= MAX_RANGE_LENGTH) {
                current[1] = b - current[0] + 1;
            }
            else {
                current = new long[]{b, 1};
                merged.add(current);
            }
        }

        // spread the ranges over identifiers
        final List<List<long[]>> perDid = new ArrayList<List<long[]>>();
        List<long[]> did = null;
        int didBytes = 0;
        for (long[] r : merged) {
            if (did == null || did.size() == MAX_RANGES_PER_DID
                    || didBytes + r[1] > MAX_DID_BYTES) {
                did = new ArrayList<long[]>();
                perDid.add(did);
                didBytes = 0;
            }
            did.add(r);
            didBytes += (int) r[1];
        }
        if (perDid.size() > maxDids) {
            throw new UnsupportedProtocolException(MessageFormat.format(
                    rb.getString("TOOMANYRANGES"), String.valueOf(merged.size()),
                    String.valueOf(perDid.size()), String.valueOf(maxDids)));
        }

        // reply offset and identifier of every needed byte
        final Map<Long, Integer> offsetOf = new HashMap<Long, Integer>();
        final Map<Long, Integer> didOf = new HashMap<Long, Integer>();
        int offset = 1;                                    // 0x62
        final int[] didIds = new int[perDid.size()];
        for (int i = 0; i < perDid.size(); i++) {
            didIds[i] = FIRST_DID + i;
            offset += 2;                                   // DID echo
            for (long[] r : perDid.get(i)) {
                for (int k = 0; k < r[1]; k++) {
                    offsetOf.put(r[0] + k, offset + k);
                    didOf.put(r[0] + k, i);
                }
                offset += (int) r[1];
            }
        }
        if (offset > MAX_REPLY_BYTES) {
            throw new UnsupportedProtocolException(MessageFormat.format(
                    rb.getString("REPLYTOOLONG"), String.valueOf(offset),
                    String.valueOf(MAX_REPLY_BYTES)));
        }

        final Map<String, int[]> positions = new HashMap<String, int[]>();
        final List<List<String>> names = new ArrayList<List<String>>();
        for (int i = 0; i < perDid.size(); i++) {
            names.add(new ArrayList<String>());
        }
        for (Map.Entry<String, long[]> e : queryBytes.entrySet()) {
            final long[] bytes = e.getValue();
            final int[] pos = new int[bytes.length];
            for (int k = 0; k < bytes.length; k++) {
                pos[k] = offsetOf.get(bytes[k]);
                final List<String> n = names.get(didOf.get(bytes[k]));
                if (!n.contains(queryNames.get(e.getKey()))) {
                    n.add(queryNames.get(e.getKey()));
                }
            }
            positions.put(e.getKey(), pos);
        }
        return new SUBUDSAddressPlan(didIds, perDid, positions, names, offset);
    }

    /**
     * The RAM bytes a query reads, in order: its addresses if it lists one per
     * byte, otherwise consecutive bytes from its first address.
     */
    static long[] byteAddresses(EcuQuery query) {
        final String[] addresses = query.getAddresses();
        final int dataLength = EcuQueryData.getDataLength(query);
        final long[] bytes = new long[dataLength];
        if (addresses.length >= dataLength) {
            for (int k = 0; k < dataLength; k++) {
                bytes[k] = expand(addresses[k]);
            }
        }
        else {
            final long start = expand(addresses[0]);
            for (int k = 0; k < dataLength; k++) {
                bytes[k] = start + k;
            }
        }
        return bytes;
    }

    /** 0xF8CD54 -> 0xFFF8CD54 (3-byte RAM address with the top bit set). */
    static long expand(String address) {
        String hex = address.trim();
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        long value = Long.parseLong(hex, 16);
        if (hex.length() <= 6 && (value & 0x800000L) != 0) {
            value |= 0xFF000000L;
        }
        return value;
    }

    public int[] getDids() {
        return dids.clone();
    }

    /** {start, length} of each range of identifier number i (0 = 0xF300). */
    public List<long[]> getRanges(int i) {
        return Collections.unmodifiableList(ranges.get(i));
    }

    public int getRangeCount() {
        int n = 0;
        for (List<long[]> r : ranges) {
            n += r.size();
        }
        return n;
    }

    /** Names of the parameters whose bytes identifier number i (0 = 0xF300) carries. */
    public List<String> getParameterNames(int i) {
        return Collections.unmodifiableList(names.get(i));
    }

    /** Offset of each data byte of the query within the 0x62 reply (the 0x62 byte is offset 0). */
    public int[] getPositions(EcuQuery query) {
        return positions.get(query.getHex());
    }

    /** Length of the 0x62 reply, without the CAN ID. */
    public int getReplyLength() {
        return replyLength;
    }
}

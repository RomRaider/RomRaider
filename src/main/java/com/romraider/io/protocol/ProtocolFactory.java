/*
 * RomRaider Open-Source Tuning, Logging and Reflashing
 * Copyright (C) 2006-2012 RomRaider.com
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

package com.romraider.io.protocol;

import java.util.HashMap;
import java.util.Map;

import com.romraider.logger.ecu.comms.io.protocol.LoggerProtocol;
import com.romraider.logger.ecu.exception.UnsupportedProtocolException;

public final class ProtocolFactory {
    /**
     * Protocol ids that are their own section of the logger definition but
     * use another protocol's classes. A section keeps parameter ids unique per
     * ECU family: the Subaru SH725xx, RH850 and MPC574xR ECUs all log with the
     * SUBUDS requests, each with its own parameters, module and limits.
     */
    private static final Map<String, String> IMPLEMENTATION = new HashMap<String, String>();
    static {
        IMPLEMENTATION.put("SH725XX", "SUBUDS");
        IMPLEMENTATION.put("RH850", "SUBUDS");
        IMPLEMENTATION.put("MPC574XR", "SUBUDS");
    }

    private ProtocolFactory() {
    }

    /**
     * The protocol whose classes serve this protocol id: the id itself unless
     * it is listed above. Used by every factory that finds a class by the
     * protocol name.
     */
    public static String implementationOf(String protocol) {
        final String impl = IMPLEMENTATION.get(protocol.toUpperCase());
        return impl == null ? protocol : impl;
    }

    public static LoggerProtocol getProtocol(String protocol, String transport) {
        String className = getClassName(protocol, transport);
        try {
            Class<?> cls = Class.forName(className);
            try {
                // a protocol class may take the id it was selected as (see implementationOf)
                return (LoggerProtocol) cls.getConstructor(String.class).newInstance(protocol);
            } catch (NoSuchMethodException e) {
                return (LoggerProtocol) cls.newInstance();
            }
        } catch (Exception e) {
            throw new UnsupportedProtocolException("Protocol class for " +
                    protocol + "/" + transport + " not found: " + className);
        }
    }

    private static String getClassName(String protocol, String transport) {
        protocol = implementationOf(protocol);
        Package pkg = ProtocolFactory.class.getPackage();
        return pkg.getName() + "." + protocol.toLowerCase() + "." +
        transport.toLowerCase() + "." + protocol.toUpperCase() + "LoggerProtocol";
    }
}

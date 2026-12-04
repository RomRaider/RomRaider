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

package com.romraider.logger.ecu.comms.learning;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileWriter;

import org.junit.Test;

import com.romraider.io.protocol.ProtocolFactory;
import com.romraider.io.protocol.subuds.iso15765.SUBUDSLoggerProtocol;

/**
 * The SH725XX, RH850 and MPC574XR protocol sections use the SUBUDS classes
 * under their own ids (ProtocolFactory.implementationOf), with the identifier
 * limit of each id's ECUs, and the learning block is
 * read from the selected protocol's section only (the same ECU id can't match a
 * block in the other section).
 */
public class SUBUDSProtocolIdsTest {

    private static File definition() throws Exception {
        final File f = File.createTempFile("rh850-learning", ".xml");
        f.deleteOnExit();
        final FileWriter w = new FileWriter(f);
        w.write("<logger><protocols>"
                + "<protocol id=\"SUBUDS\"><ecuparams><ecuparam id=\"P8\"><ecu id=\"A529A02007\"><address>0xF8B144</address></ecu></ecuparam></ecuparams>"
                + "<learning flkcrows=\"7\" endian=\"big\"><learningecu ids=\"A529A02007\" flkc=\"0xF81414\"/></learning></protocol>"
                + "<protocol id=\"RH850\"><ecuparams><ecuparam id=\"P8\"><ecu id=\"F02CB17107\"><address>0xFEF06714</address></ecu></ecuparam></ecuparams>"
                + "<learning flkcrows=\"4\" endian=\"little\"><learningecu ids=\"F02CB17107\" flkc=\"0xFEEF9554\" dam=\"0xFEEF959B\"/></learning></protocol>"
                + "</protocols></logger>");
        w.close();
        return f;
    }

    @Test
    public void familiesUseTheSubudsClasses() {
        for (String id : new String[]{"SH725XX", "RH850", "MPC574XR", "rh850"}) {
            assertEquals("SUBUDS", ProtocolFactory.implementationOf(id));
            assertEquals(SUBUDSLoggerProtocol.class, ProtocolFactory.getProtocol(id, "ISO15765").getClass());
            assertEquals(SUBUDSLearningTableValues.class, LearningTableValuesFactory.getManager(id).getClass());
        }
        assertEquals("SSM", ProtocolFactory.implementationOf("SSM"));
        assertEquals("SUBUDS", ProtocolFactory.implementationOf("SUBUDS"));
    }

    @Test
    public void identifierLimitOfTheSelectedId() {
        assertEquals(20, ((SUBUDSLoggerProtocol) ProtocolFactory.getProtocol("SUBUDS", "ISO15765")).getMaxDids());
        assertEquals(20, ((SUBUDSLoggerProtocol) ProtocolFactory.getProtocol("SH725XX", "ISO15765")).getMaxDids());
        assertEquals(20, ((SUBUDSLoggerProtocol) ProtocolFactory.getProtocol("RH850", "ISO15765")).getMaxDids());
        assertEquals(11, ((SUBUDSLoggerProtocol) ProtocolFactory.getProtocol("MPC574XR", "ISO15765")).getMaxDids());
        assertEquals(20, new SUBUDSLoggerProtocol().getMaxDids());
    }

    @Test
    public void learningBlockOfTheSelectedProtocol() throws Exception {
        final SUBUDSLearningDefinition rh = SUBUDSLearningDefinition.load(definition(), "RH850", "F02CB17107");
        assertEquals("0xFEEF9554", rh.address("flkc"));
        assertEquals("0xFEEF959B", rh.address("dam"));
        assertEquals(4, rh.getInt("flkcrows", 7));
        assertEquals("little", rh.get("endian", "big"));
        assertNull(SUBUDSLearningDefinition.load(definition(), "RH850", "A529A02007"));
        assertNull(SUBUDSLearningDefinition.load(definition(), "F02CB17107"));          // SUBUDS section
        assertEquals("0xF81414", SUBUDSLearningDefinition.load(definition(), "A529A02007").address("flkc"));
    }
}

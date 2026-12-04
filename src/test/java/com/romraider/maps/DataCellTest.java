/*
 * RomRaider Open-Source Tuning, Logging and Reflashing
 * Copyright (C) 2006-2025 RomRaider.com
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

package com.romraider.maps;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.util.Arrays;

import org.junit.Before;
import org.junit.Test;

// Converting and writing single cells
public class DataCellTest {
    private static final String X = "<scaling expression=\"x\" to_byte=\"x\" format=\"#\" coarseincrement=\"1\"/>";
    private static final String TABLES =
            "<table name=\"Byte\" type=\"1D\" storageaddress=\"0x16\" storagetype=\"uint8\">" + X + "</table>"
            + "<table name=\"Square\" type=\"1D\" storageaddress=\"0x18\" storagetype=\"uint8\">"
            + "<scaling expression=\"x*x\" format=\"#\"/></table>"
            + "<table name=\"Floats\" type=\"1D\" storageaddress=\"0x20\" storagetype=\"float\" sizey=\"2\">" + X + "</table>"
            + "<table name=\"SecondFloat\" type=\"1D\" storageaddress=\"0x24\" storagetype=\"float\">" + X + "</table>"
            + "<table name=\"Locked\" type=\"1D\" storageaddress=\"0x2C\" storagetype=\"uint8\" locked=\"true\">" + X + "</table>"
            + "<table name=\"Omitted\" type=\"1D\" storageaddress=\"0x2D\" storagetype=\"uint8\" omit=\"true\">" + X + "</table>"
            + "<table name=\"AfterOmitted\" type=\"1D\" storageaddress=\"0x2E\" storagetype=\"uint8\">" + X + "</table>"
            + "<table name=\"Movi\" type=\"1D\" storageaddress=\"0x34\" storagetype=\"movi20\">" + X + "</table>"
            + "<table name=\"MoviS\" type=\"1D\" storageaddress=\"0x38\" storagetype=\"movi20s\">" + X + "</table>";

    private byte[] bin;
    private Rom rom;

    @Before
    public void load() throws Exception {
        bin = RomFixture.image(64);
        System.arraycopy(new byte[] {0x3F, (byte) 0xC0, 0, 0, 0x40, 0x20, 0, 0}, 0, bin, 0x20, 8);
        bin[0x2C] = 5;
        // MOVI20 #-2,R10 and MOVI20S #0x1000,R11
        System.arraycopy(new byte[] {0x0A, (byte) 0xF0, (byte) 0xFF, (byte) 0xFE, 0x0B, 0x01, 0x00, 0x10}, 0, bin, 0x33, 8);
        rom = RomFixture.load(RomFixture.rom("CELLS", 64, TABLES), bin);
    }

    private DataCell cell(String table) {
        return cell(table, 0);
    }

    private DataCell cell(String table, int index) {
        return rom.getTableByName(table).getData()[index];
    }

    @Test
    public void approximationGivesTheClosestStoredValue() throws Exception {
        cell("Square").setRealValue("26");
        assertEquals(5, cell("Square").getBinValue(), 0);
    }

    @Test
    public void integerCellsRoundWrittenValues() throws Exception {
        cell("Byte").setBinValue(2.6);
        assertEquals(3, cell("Byte").getBinValue(), 0);
    }

    @Test
    public void incrementOnALockedTableReturns() throws Exception {
        cell("Locked").increment(1);
        assertEquals(5, cell("Locked").getBinValue(), 0);
    }

    @Test
    public void floatTablesShareFourByteCells() throws Exception {
        cell("Floats", 1).setBinValue(7.25);
        assertEquals(7.25, cell("SecondFloat").getBinValue(), 0);
    }

    @Test
    public void movi20KeepsTheInstructionAroundTheImmediate() throws Exception {
        assertEquals(-2, cell("Movi").getBinValue(), 0);
        assertEquals(0x1000, cell("MoviS").getBinValue(), 0);
        cell("Movi").setBinValue(0x12345);
        cell("MoviS").setBinValue(0x23400);
        assertArrayEquals(new byte[] {0x0A, 0x10, 0x23, 0x45, 0x0B, 0x01, 0x02, 0x34}, Arrays.copyOfRange(bin, 0x33, 0x3B));
    }

    @Test
    public void memModelByteOrderStaysWithItsRom() throws Exception {
        byte[] little = RomFixture.image(64);
        System.arraycopy(new byte[] {0, 0, (byte) 0xC0, 0x3F}, 0, little, 0x20, 4);
        String definition = RomFixture.rom("LITTLE", 64,
                "<table name=\"Float\" type=\"1D\" storageaddress=\"0x20\" storagetype=\"float\">" + X + "</table>")
                .replace("</romid>", "<memmodel endian=\"little\">TEST</memmodel></romid>");
        assertEquals(1.5, RomFixture.load(definition, little).getTableByName("Float").getData()[0].getBinValue(), 0);

        // An image opened next, without a memmodel, keeps its own byte order
        Rom other = RomFixture.load(RomFixture.rom("CELLS", 64, TABLES), bin);
        assertEquals(1.5, other.getTableByName("Floats").getData()[0].getBinValue(), 0);
    }

    @Test
    public void tablesAfterAnOmittedTableAreLoaded() {
        assertNotNull(rom.getTableByName("AfterOmitted"));
    }

    @Test
    public void clampsTheUserLevel() {
        Table table = rom.getTableByName("Byte");
        table.setUserLevel(9);
        assertEquals(5, table.getUserLevel());
        table.setUserLevel(0);
        assertEquals(1, table.getUserLevel());
    }
}

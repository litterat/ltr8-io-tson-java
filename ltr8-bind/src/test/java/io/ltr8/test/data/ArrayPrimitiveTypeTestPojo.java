/*
 * Copyright (c) 2020-2021, Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.ltr8.test.data;

import io.ltr8.bind.annotation.Record;

@Record
public class ArrayPrimitiveTypeTestPojo {

	private boolean[] pBoolean;
	private Boolean[] oBoolean;
	private byte[] pByte;
	private Byte[] oByte;
	private char[] pChar;
	private Character[] oChar;
	private short[] pShort;
	private Short[] oShort;
	private int[] pInteger;
	private Integer[] oInteger;
	private long[] pLong;
	private Long[] oLong;
	private float[] pFloat;
	private Float[] oFloat;
	private double[] pDouble;
	private Double[] oDouble;
	private String[] string;

	public boolean[] getpBoolean() {
		return pBoolean;
	}

	public void setpBoolean(boolean[] pBoolean) {
		this.pBoolean = pBoolean;
	}

	public Boolean[] getoBoolean() {
		return oBoolean;
	}

	public void setoBoolean(Boolean[] oBoolean) {
		this.oBoolean = oBoolean;
	}

	public byte[] getpByte() {
		return pByte;
	}

	public void setpByte(byte[] pByte) {
		this.pByte = pByte;
	}

	public Byte[] getoByte() {
		return oByte;
	}

	public void setoByte(Byte[] oByte) {
		this.oByte = oByte;
	}

	public char[] getpChar() {
		return pChar;
	}

	public void setpChar(char[] pChar) {
		this.pChar = pChar;
	}

	public Character[] getoChar() {
		return oChar;
	}

	public void setoChar(Character[] oChar) {
		this.oChar = oChar;
	}

	public short[] getpShort() {
		return pShort;
	}

	public void setpShort(short[] pShort) {
		this.pShort = pShort;
	}

	public Short[] getoShort() {
		return oShort;
	}

	public void setoShort(Short[] oShort) {
		this.oShort = oShort;
	}

	public int[] getpInteger() {
		return pInteger;
	}

	public void setpInteger(int[] pInteger) {
		this.pInteger = pInteger;
	}

	public Integer[] getoInteger() {
		return oInteger;
	}

	public void setoInteger(Integer[] oInteger) {
		this.oInteger = oInteger;
	}

	public long[] getpLong() {
		return pLong;
	}

	public void setpLong(long[] pLong) {
		this.pLong = pLong;
	}

	public Long[] getoLong() {
		return oLong;
	}

	public void setoLong(Long[] oLong) {
		this.oLong = oLong;
	}

	public float[] getpFloat() {
		return pFloat;
	}

	public void setpFloat(float[] pFloat) {
		this.pFloat = pFloat;
	}

	public Float[] getoFloat() {
		return oFloat;
	}

	public void setoFloat(Float[] oFloat) {
		this.oFloat = oFloat;
	}

	public double[] getpDouble() {
		return pDouble;
	}

	public void setpDouble(double[] pDouble) {
		this.pDouble = pDouble;
	}

	public Double[] getoDouble() {
		return oDouble;
	}

	public void setoDouble(Double[] oDouble) {
		this.oDouble = oDouble;
	}

	public String[] getString() {
		return string;
	}

	public void setString(String[] string) {
		this.string = string;
	}

}

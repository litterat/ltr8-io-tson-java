/*
 * Copyright (c) 2020, Litterat Pty Ltd. All Rights Reserved.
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
package io.ltr8.bind.bridge;

import io.ltr8.bind.annotation.Field;

/**
 * The crossing between one component's Java type and its data type, named by {@link Field#bridge}. An
 * implementation has a public constructor taking no arguments.
 *
 * @param <D> the data type the wire carries
 * @param <T> the component's Java type
 */
public interface DataBridge<D, T> {

	D toData(T object);

	T toObject(D data);
}

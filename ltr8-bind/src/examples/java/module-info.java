/*
 * Copyright (c) Litterat Pty Ltd. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */

// A module of its own so that an example reaches only what io.ltr8.bind exports: one that needs more has found a
// gap in the public API, and fails to compile here.
module io.ltr8.bind.examples {
    requires io.ltr8.bind;

    exports io.ltr8.bind.examples.mapper;
}

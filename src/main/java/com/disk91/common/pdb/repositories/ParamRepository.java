/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2025.
 *
 *    Permission is hereby granted, free of charge, to any person obtaining a copy of this software
 *    and associated documentation files (the "Software"), to deal in the Software without restriction,
 *    including without limitation the rights to use, copy, modify, merge, publish, distribute,
 *    sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is
 *    furnished to do so, subject to the following conditions:
 *
 *    The above copyright notice and this permission notice shall be included in all copies or
 *    substantial portions of the Software.
 *
 *    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 *    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS
 *    FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS
 *    OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 *    WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR
 *    IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.disk91.common.pdb.repositories;

import com.disk91.common.pdb.entities.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface ParamRepository extends CrudRepository<Param, String> {

    Param findByParamKey(String paramKey);

    /**
     * Update the long value of a parameter only when it still has the expected value (compare and set): a change made
     * in parallel (other instance, manual update) is never overwritten
     * @param paramKey - parameter key
     * @param expected - expected current value
     * @param value - new value
     * @param label - new string value (readable form of the value)
     * @return 1 when updated, 0 when the current value is not the expected one
     */
    @Modifying
    @Transactional
    @Query("UPDATE Param p SET p.longValue = :value, p.stringValue = :label WHERE p.paramKey = :paramKey AND p.longValue = :expected")
    int updateLongValueIf(@org.springframework.data.repository.query.Param("paramKey") String paramKey,
                          @org.springframework.data.repository.query.Param("expected") long expected,
                          @org.springframework.data.repository.query.Param("value") long value,
                          @org.springframework.data.repository.query.Param("label") String label);

}

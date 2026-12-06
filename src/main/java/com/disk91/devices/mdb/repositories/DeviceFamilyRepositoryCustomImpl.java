/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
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
package com.disk91.devices.mdb.repositories;

import com.disk91.devices.interfaces.DeviceFamilyFilter;
import com.disk91.devices.interfaces.DeviceFamilyScope;
import com.disk91.devices.mdb.entities.DeviceFamily;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public class DeviceFamilyRepositoryCustomImpl implements DeviceFamilyRepositoryCustom {

    @Autowired
    protected MongoTemplate mongoTemplate;

    /**
     * Build the query criteria from the filter: visibility rules and optional search criteria.
     * @param filter - access rights and criteria
     * @param ignored - hierarchy level to not filter on (used when listing this level), can be null
     * @return the combined criteria
     */
    protected Criteria buildCriteria(DeviceFamilyFilter filter, DeviceFamilyFilter.HierarchyLevel ignored) {
        ArrayList<Criteria> and = new ArrayList<>();

        // Visibility: public, owned or shared with one of the groups accessible to the user (sub-groups included)
        if ( !filter.allAccess() ) {
            ArrayList<Criteria> or = new ArrayList<>();
            or.add(Criteria.where("scope").is(DeviceFamilyScope.PUBLIC));
            or.add(Criteria.where("owner").is(filter.ownerLogin()));
            if ( filter.groups() != null && !filter.groups().isEmpty() ) {
                or.add(new Criteria().andOperator(
                        Criteria.where("scope").is(DeviceFamilyScope.SHARED),
                        Criteria.where("sharedWith").in(filter.groups())
                ));
            }
            and.add(new Criteria().orOperator(or));
        }

        // Search criteria, values are passed as parameters, never interpreted as operators
        if ( filter.scope() != null ) and.add(Criteria.where("scope").is(filter.scope()));
        if ( isSet(filter.vendor()) && ignored != DeviceFamilyFilter.HierarchyLevel.VENDOR )
            and.add(Criteria.where(DeviceFamilyFilter.HierarchyLevel.VENDOR.getField()).is(filter.vendor()));
        if ( isSet(filter.type()) && ignored != DeviceFamilyFilter.HierarchyLevel.TYPE )
            and.add(Criteria.where(DeviceFamilyFilter.HierarchyLevel.TYPE.getField()).is(filter.type()));
        if ( isSet(filter.model()) && ignored != DeviceFamilyFilter.HierarchyLevel.MODEL )
            and.add(Criteria.where(DeviceFamilyFilter.HierarchyLevel.MODEL.getField()).is(filter.model()));
        if ( isSet(filter.version()) && ignored != DeviceFamilyFilter.HierarchyLevel.VERSION )
            and.add(Criteria.where(DeviceFamilyFilter.HierarchyLevel.VERSION.getField()).is(filter.version()));
        if ( filter.tags() != null && !filter.tags().isEmpty() )
            and.add(Criteria.where("tags").all(filter.tags()));
        if ( isSet(filter.name()) )
            and.add(Criteria.where("name").regex(Pattern.quote(filter.name()), "i"));

        if ( and.isEmpty() ) return new Criteria();
        return new Criteria().andOperator(and);
    }

    private static boolean isSet(String s) {
        return s != null && !s.isEmpty();
    }

    @Override
    public List<DeviceFamily> searchFamilies(DeviceFamilyFilter filter, int page, int size) {
        Query q = new Query(buildCriteria(filter, null))
                .with(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("_id")))
                .skip((long) page * size)
                .limit(size);
        return mongoTemplate.find(q, DeviceFamily.class);
    }

    @Override
    public long countFamilies(DeviceFamilyFilter filter) {
        return mongoTemplate.count(new Query(buildCriteria(filter, null)), DeviceFamily.class);
    }

    @Override
    public List<String> findDistinctHierarchyValues(DeviceFamilyFilter.HierarchyLevel level, DeviceFamilyFilter filter) {
        Query q = new Query(buildCriteria(filter, level));
        List<String> values = mongoTemplate.findDistinct(q, level.getField(), DeviceFamily.class, String.class);

        // Drop empty values (optional hierarchy levels) and sort for display
        ArrayList<String> result = new ArrayList<>(values.size());
        for ( String v : values ) {
            if ( v != null && !v.isEmpty() ) result.add(v);
        }
        result.sort(String::compareTo);
        return result;
    }

    @Override
    public List<String> findDistinctTags(DeviceFamilyFilter filter, String prefix, int max) {
        Criteria c = buildCriteria(filter, null);
        // Restrict to the families having at least one tag starting with the prefix (anchored, quoted, index usable)
        if ( isSet(prefix) ) {
            c = new Criteria().andOperator(c, Criteria.where("tags").regex("^" + Pattern.quote(prefix)));
        }
        List<String> values = mongoTemplate.findDistinct(new Query(c), "tags", DeviceFamily.class, String.class);

        // A matching family can also carry other tags, keep only the ones matching the prefix
        ArrayList<String> result = new ArrayList<>(values.size());
        for ( String v : values ) {
            if ( v == null || v.isEmpty() ) continue;
            if ( isSet(prefix) && !v.startsWith(prefix) ) continue;
            result.add(v);
        }
        result.sort(String::compareTo);
        if ( max > 0 && result.size() > max ) return new ArrayList<>(result.subList(0, max));
        return result;
    }
}

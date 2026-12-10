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

import com.disk91.devices.interfaces.DeviceFilter;
import com.disk91.devices.interfaces.DeviceSort;
import com.disk91.devices.interfaces.DeviceState;
import com.disk91.devices.mdb.entities.Device;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.Aggregation;
import org.springframework.data.mongodb.core.aggregation.AggregationOperation;
import org.springframework.data.mongodb.core.aggregation.AggregationOptions;
import org.springframework.data.mongodb.core.aggregation.TypedAggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

public class DevicesRepositoryCustomImpl implements DevicesRepositoryCustom {

    @Autowired
    protected MongoTemplate mongoTemplate;

    /**
     * Build the query criteria from the filter. Values are passed as parameters, never interpreted as operators.
     * @param filter - rights and criteria
     * @return the combined criteria
     */
    protected Criteria buildCriteria(DeviceFilter filter) {
        ArrayList<Criteria> and = new ArrayList<>();

        // Rights: devices of the accessible groups
        if ( !filter.allAccess() ) {
            and.add(Criteria.where("associatedGroups.groupId").in(filter.groups()));
        }
        // Explicit states are searched as requested (advanced filters), otherwise the lost, trashed and deleted devices
        // are hidden unless all the states are requested
        if ( filter.states() != null && !filter.states().isEmpty() ) {
            and.add(Criteria.where("devState").in(filter.states()));
        } else if ( !filter.allStates() ) {
            and.add(Criteria.where("devState").nin(DeviceState.HIDDEN_BY_DEFAULT));
        }
        if ( filter.tags() != null && !filter.tags().isEmpty() ) and.add(Criteria.where("tags").all(filter.tags()));
        if ( isSet(filter.name()) ) and.add(Criteria.where("name").regex(Pattern.quote(filter.name()), "i"));

        // One of the identifiers, exact match
        if ( isSet(filter.anyId()) ) {
            ArrayList<Criteria> or = new ArrayList<>();
            if ( ObjectId.isValid(filter.anyId()) ) or.add(Criteria.where("_id").is(new ObjectId(filter.anyId())));
            or.add(Criteria.where("publicId").is(filter.anyId()));
            or.add(Criteria.where("nearFieldId").is(filter.anyId()));
            or.add(Criteria.where("customerId").is(filter.anyId()));
            or.add(Criteria.where("onboardingId").is(filter.anyId()));
            or.add(Criteria.where("dataStreamId").is(filter.anyId()));
            or.add(Criteria.where("hardwareIds.id").is(filter.anyId()));
            or.add(Criteria.where("communicationIds.params.values").is(filter.anyId()));
            and.add(new Criteria().orOperator(or));
        }

        // Attribute key, and value when given, in the same parameter
        if ( isSet(filter.attributeKey()) ) {
            Criteria p = Criteria.where("key").is(filter.attributeKey());
            if ( isSet(filter.attributeValue()) ) p = p.and("values").is(filter.attributeValue());
            and.add(Criteria.where("attributes.params").elemMatch(p));
        }

        if ( and.isEmpty() ) return new Criteria();
        return new Criteria().andOperator(and);
    }

    private static boolean isSet(String s) {
        return s != null && !s.isEmpty();
    }

    // Fields of the devices used to display and sort a list, read from the matching devices and the master devices
    private static final List<String> LIST_FIELDS = List.of("name", "lastSeenDateMs", "batteryLevel", "firmwareVersion");

    /**
     * Expression true when the sort value is missing: never seen, unknown battery, no firmware version or no name
     * @param sort - sort field
     * @return the aggregation expression
     */
    private static Document missingValue(DeviceSort sort) {
        String f = "$" + sort.getField();
        return switch ( sort ) {
            case LAST_SEEN, BATTERY_LEVEL -> new Document("$lte", Arrays.asList(new Document("$ifNull", Arrays.asList(f, 0)), 0));
            case NAME, FIRMWARE_VERSION -> new Document("$eq", Arrays.asList(new Document("$ifNull", Arrays.asList(f, "")), ""));
        };
    }

    @Override
    public DeviceRootPage searchDeviceRoots(DeviceFilter filter, DeviceSort.Order sortOrder, int page, int size) {
        final DeviceSort.Order order = ( sortOrder != null ) ? sortOrder : DeviceSort.Order.DEFAULT;

        // Only the fields needed, the display id is the master device id for an instance
        Document projection = new Document("instanceOfId", 1);
        for ( String f : LIST_FIELDS ) projection.append(f, 1);
        AggregationOperation project = ctx -> new Document("$project", projection);
        AggregationOperation addRoot = ctx -> new Document("$addFields", new Document("rootId",
                new Document("$cond", List.of(
                        new Document("$gt", List.of(new Document("$ifNull", List.of("$instanceOfId", "")), "")),
                        "$instanceOfId",
                        new Document("$toString", "$_id")
                ))
        ));
        Document group = new Document("_id", "$rootId")
                .append("members", new Document("$push", new Document("$toString", "$_id")))
                .append("instance", new Document("$max", new Document("$ne", List.of("$rootId", new Document("$toString", "$_id")))));
        for ( String f : LIST_FIELDS ) group.append(f, new Document("$first", "$" + f));
        AggregationOperation groupByRoot = ctx -> new Document("$group", group);

        // The values of a master device are read only for the entries coming from instances, the join is on the _id
        // index (MongoDB 5+ localField / foreignField with pipeline); without master device the instance values stay
        Document rootValues = new Document();
        for ( String f : LIST_FIELDS ) {
            rootValues.append(f, new Document("$cond", Arrays.asList(
                    new Document("$gt", Arrays.asList(new Document("$size", "$root"), 0)),
                    new Document("$arrayElemAt", Arrays.asList("$root." + f, 0)),
                    "$" + f
            )));
        }
        Document rootProjection = new Document();
        for ( String f : LIST_FIELDS ) rootProjection.append(f, 1);
        AggregationOperation facet = ctx -> new Document("$facet", new Document()
                .append("total", List.of(new Document("$count", "n")))
                .append("page", List.of(
                        new Document("$addFields", new Document("rootObjId", new Document("$cond", Arrays.asList(
                                "$instance",
                                new Document("$convert", new Document("input", "$_id").append("to", "objectId")
                                        .append("onError", null).append("onNull", null)),
                                null
                        )))),
                        new Document("$lookup", new Document("from", "devices")
                                .append("localField", "rootObjId")
                                .append("foreignField", "_id")
                                .append("pipeline", List.of(new Document("$project", rootProjection)))
                                .append("as", "root")),
                        new Document("$addFields", rootValues),
                        new Document("$addFields", new Document("sortMissing", missingValue(order.sort()))),
                        new Document("$sort", new Document("sortMissing", 1)
                                .append(order.sort().getField(), order.ascending() ? 1 : -1)
                                .append("name", 1)
                                .append("_id", 1)),
                        new Document("$skip", (long) page * size),
                        new Document("$limit", size),
                        new Document("$project", new Document("members", 1).append("name", 1))
                ))
        );
        TypedAggregation<Device> agg = Aggregation.newAggregation(
                Device.class,
                Aggregation.match(buildCriteria(filter)),
                project,
                addRoot,
                groupByRoot,
                facet
        ).withOptions(AggregationOptions.builder().allowDiskUse(true).build());

        Document result = mongoTemplate.aggregate(agg, Document.class).getUniqueMappedResult();
        ArrayList<DeviceRoot> roots = new ArrayList<>();
        long total = 0;
        if ( result != null ) {
            List<Document> t = result.getList("total", Document.class);
            if ( t != null && !t.isEmpty() ) total = ((Number) t.getFirst().get("n")).longValue();
            List<Document> p = result.getList("page", Document.class);
            if ( p != null ) {
                for ( Document d : p ) {
                    String name = d.getString("name");
                    roots.add(new DeviceRoot(d.getString("_id"), d.getList("members", String.class), ( name != null ) ? name : ""));
                }
            }
        }
        return new DeviceRootPage(roots, total);
    }

    @Override
    public List<Device> searchDevices(DeviceFilter filter, int page, int size) {
        Query q = new Query(buildCriteria(filter))
                .with(Sort.by(Sort.Order.asc("name"), Sort.Order.asc("_id")))
                .skip((long) page * size)
                .limit(size);
        return mongoTemplate.find(q, Device.class);
    }

    @Override
    public long countDevices(DeviceFilter filter) {
        return mongoTemplate.count(new Query(buildCriteria(filter)), Device.class);
    }
}

/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2024.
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
package com.disk91.capture.services;

import com.disk91.capture.config.CaptureConfig;
import com.disk91.capture.mdb.entities.Protocols;
import com.disk91.capture.mdb.repositories.ProtocolsRepository;
import com.disk91.common.config.CommonConfig;
import com.disk91.common.config.ModuleCatalog;
import com.disk91.common.tools.Now;
import com.disk91.common.tools.exceptions.ITNotFoundException;
import com.disk91.common.tools.exceptions.ITOverQuotaException;
import com.disk91.common.tools.exceptions.ITParseException;
import com.disk91.common.tools.exceptions.ITTooManyException;
import com.disk91.integration.api.interfaces.IntegrationQuery;
import com.disk91.integration.services.IntegrationService;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static com.disk91.capture.integration.CaptureActions.CAPTURE_ACTION_RELOAD_CACHE_PROTOCOL;

@Service
public class CaptureProtocolsCache {

    private final Logger log = LoggerFactory.getLogger(this.getClass());

    // The idea is to have a cache that can be extended, similar to roles, and that allows defining protocols with subtypes
    // to properly represent injections and to adapt to protocols for decoding, metadata interpretation and other tasks.

    // global cache of roles
    protected ConcurrentHashMap<String,Protocols> protocolsCache = new ConcurrentHashMap<>();

    @Autowired
    protected ProtocolsRepository protocolsRepository;

    @Autowired
    protected CommonConfig commonConfig;

    @Autowired
    protected IntegrationService integrationService;

    @Autowired
    protected CaptureConfig captureConfig;

    // ---- Large example of platform protocols definition ----
    /*
        "{'id':'system-lorawan-helium-legacy', 'version':1, " +
          "'protocolFamily':'protocol-lorawan', 'protocolType':'protocol-helium', 'protocolVersion':'protocol-version-legacy', 'description':'lorawan-helium-legacy','enDescription':'Helium legacy', " +
          "'processingClassName':'com.disk91.capture.drivers.standard.LoraWanHeliumChirpstackV4Driver', 'creationBy':'system', 'creationMs':0, 'defaultWideOpen':false, " +
          "'mandatoryFields':[ " +
            "{ 'name':'protocol-server-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-lorawan-helium-chirp-v4-api-endpoint', 'enDescription': 'Helium Chirpstack Api Endpoint'}," +
            "{ 'name':'protocol-param-bool', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-lorawan-helium-chirp-v4-bool', 'enDescription': 'Helium Boolean Api Endpoint'}," +
            "{ 'name':'protocol-param-enum', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4]', 'description':'protocol-lorawan-helium-chirp-v4-apienum', 'enDescription': 'Enum single'}," +
            "{ 'name':'protocol-param-enum-mul', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4],multiple', 'description':'protocol-lorawan-helium-chirp-v4-enum-multt', 'enDescription': 'Enum multiple'}," +
            "{ 'name':'protocol-param-number', 'unique': false, 'encrypted' : false, 'valueType':'number', 'description':'protocol-lorawan-helium-chirp-v4-number', 'enDescription': 'Helium Chirpstack Number'}," +
            "{ 'name':'protocol-param-number-limit', 'unique': false, 'encrypted' : false, 'valueType':'number,5,20', 'description':'protocol-lorawan-helium-chirp-v4-number-limit', 'enDescription': 'Helium Chirpstack Number Limit'}," +
            "{ 'name':'protocol-param-number-decimal', 'unique': false, 'encrypted' : false, 'valueType':'decimal,-5.1,20.4', 'description':'protocol-lorawan-helium-chirp-v4-decimal-limit', 'enDescription': 'Helium Chirpstack Decimal Limit'}," +
            "{ 'name':'protocol-param-number-date', 'unique': false, 'encrypted' : false, 'valueType':'date', 'description':'protocol-lorawan-helium-chirp-v4-date', 'enDescription': 'Helium Chirpstack Date'}" +
          "]," +
          "'protocolIds':[ " +
            "{ 'name':'protocol-id1', 'description':'protocol-lorawan-helium-chirp-v4-id1', 'enDescription': 'Helium Chirpstack Id1', 'mandatoryFields':[ " +
                "{ 'name':'protocol-server-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-lorawan-helium-chirp-v4-api-endpoint', 'enDescription': 'Helium Chirpstack Api Endpoint'}," +
                "{ 'name':'protocol-param-bool', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-lorawan-helium-chirp-v4-bool', 'enDescription': 'Helium Boolean Api Endpoint'}," +
                "{ 'name':'protocol-param-enum', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4]', 'description':'protocol-lorawan-helium-chirp-v4-apienum', 'enDescription': 'Enum single'}," +
                "{ 'name':'protocol-param-enum-mul', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4],multiple', 'description':'protocol-lorawan-helium-chirp-v4-enum-multt', 'enDescription': 'Enum multiple'}," +
                "{ 'name':'protocol-param-number', 'unique': false, 'encrypted' : false, 'valueType':'number', 'description':'protocol-lorawan-helium-chirp-v4-number', 'enDescription': 'Helium Chirpstack Number'}," +
                "{ 'name':'protocol-param-number-limit', 'unique': false, 'encrypted' : false, 'valueType':'number,5,20', 'description':'protocol-lorawan-helium-chirp-v4-number-limit', 'enDescription': 'Helium Chirpstack Number Limit'}," +
                "{ 'name':'protocol-param-number-decimal', 'unique': false, 'encrypted' : false, 'valueType':'decimal,-5.1,20.4', 'description':'protocol-lorawan-helium-chirp-v4-decimal-limit', 'enDescription': 'Helium Chirpstack Decimal Limit'}," +
                "{ 'name':'protocol-param-number-date', 'unique': false, 'encrypted' : false, 'valueType':'date', 'description':'protocol-lorawan-helium-chirp-v4-date', 'enDescription': 'Helium Chirpstack Date'}" +
            "] }," +
            "{ 'name':'protocol-id2', 'description':'protocol-lorawan-helium-chirp-v4-id2', 'enDescription': 'Helium Chirpstack Id2', 'mandatoryFields':[ " +
                "{ 'name':'protocol-server-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-lorawan-helium-chirp-v4-api-endpoint', 'enDescription': 'Helium Chirpstack Api Endpoint'}," +
                "{ 'name':'protocol-param-bool', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-lorawan-helium-chirp-v4-bool', 'enDescription': 'Helium Boolean Api Endpoint'}," +
                "{ 'name':'protocol-param-enum', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4]', 'description':'protocol-lorawan-helium-chirp-v4-apienum', 'enDescription': 'Enum single'}," +
                "{ 'name':'protocol-param-enum-mul', 'unique': false, 'encrypted' : false, 'valueType':'enum[v1|v2|v3|v4],multiple', 'description':'protocol-lorawan-helium-chirp-v4-enum-multt', 'enDescription': 'Enum multiple'}," +
                "{ 'name':'protocol-param-number', 'unique': false, 'encrypted' : false, 'valueType':'number', 'description':'protocol-lorawan-helium-chirp-v4-number', 'enDescription': 'Helium Chirpstack Number'}," +
                "{ 'name':'protocol-param-number-limit', 'unique': false, 'encrypted' : false, 'valueType':'number,5,20', 'description':'protocol-lorawan-helium-chirp-v4-number-limit', 'enDescription': 'Helium Chirpstack Number Limit'}," +
                "{ 'name':'protocol-param-number-decimal', 'unique': false, 'encrypted' : false, 'valueType':'decimal,-5.1,20.4', 'description':'protocol-lorawan-helium-chirp-v4-decimal-limit', 'enDescription': 'Helium Chirpstack Decimal Limit'}," +
                "{ 'name':'protocol-param-number-date', 'unique': false, 'encrypted' : false, 'valueType':'date', 'description':'protocol-lorawan-helium-chirp-v4-date', 'enDescription': 'Helium Chirpstack Date'}" +
            "] }," +
          "]" +
        "}",
     */


    // Platform protocols definitions, the database only stores custom protocols
    private final String [] pfProtocols = {
        "{'id':'system-lorawan-helium-chirpstack-v4', 'version':1, " +
                "'protocolFamily':'protocol-lorawan', 'protocolType':'protocol-helium', 'protocolVersion':'protocol-version-chirpstack-v4', 'description':'lorawan-helium-chirpstack-v4','enDescription':'Helium running Chirpstack V4', " +
                "'processingClassName':'com.disk91.capture.drivers.standard.LoraWanHeliumChirpstackV4Driver', 'creationBy':'system', 'creationMs':0, 'defaultWideOpen':false, " +
                "'mandatoryFields':[ " +
                  "{ 'name':'protocol-server-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-lorawan-helium-chirp-v4-api-endpoint', 'enDescription': 'Helium Chirpstack Api Endpoint'}" + "," +
                  "{ 'name':'protocol-server-api-key', 'unique': false, 'encrypted' : true, 'valueType':'string', 'description':'protocol-lorawan-helium-chirp-v4-api-apikey', 'enDescription': 'Helium Chirpstack Api Key, stored encrypted'}" + "," +
                  "{ 'name':'protocol-auto-create', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-lorawan-helium-chirp-v4-auto-create', 'enDescription': 'True when unknown device are created automatically'}" + "," +
                  "{ 'name':'protocol-auto-create-group', 'unique': false, 'encrypted' : false, 'valueType':'groupid', 'description':'protocol-lorawan-helium-chirp-v4-auto-create-group', 'enDescription': 'Group Id when the auto-create is true'}" +
                "]," +
                "'protocolIds':[ " +
                    "{ 'name':'lorawan-dynamic-ids', 'description':'protocol-lorawan-dynamic-ids', 'enDescription': 'LoRa Network Server provided device identifiers', 'mandatoryFields':[ " +
                    "] }," +
                    "{ 'name':'lorawan-static-ids', 'description':'protocol-lorawan-static-ids', 'enDescription': 'LoRaWAN OTAA static Ids', 'mandatoryFields':[ " +
                        "{ 'name':'lorawan-dev', 'unique': true, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-lorawan-id-deveui', 'enDescription': 'Device EUI64'}" + "," +
                        "{ 'name':'lorawan-join', 'unique': false, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-lorawan-id-joineui', 'enDescription': 'Join EUI, 128 bits hex format'}" + "," +
                        "{ 'name':'lorawan-key', 'unique': false, 'encrypted' : true, 'valueType':'string,^[0123456789ABCDEFabcdef]{32}$', 'description':'protocol-lorawan-id-appkey', 'enDescription': 'App Key, 128 bits hex format, stored encrypted'} " +
                    "] }" +
                " ]" +
        "}",
        "{'id':'system-lorawan-chirpstack-v4', 'version':1, " +
                "'protocolFamily':'protocol-lorawan', 'protocolType':'protocol-lorawan', 'protocolVersion':'protocol-version-chirpstack-v4', 'description':'lorawan-chirpstack-v4','enDescription':'Chirpstack V4', " +
                "'processingClassName':'com.disk91.capture.drivers.standard.LoraWanChirpstackV4Driver', 'creationBy':'system', 'creationMs':0, 'defaultWideOpen':false, " +
                "'mandatoryFields':[ " +
                  "{ 'name':'protocol-server-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-lorawan-chirp-v4-api-endpoint', 'enDescription': 'Chirpstack GPRC Api Endpoint'}" + "," +
                  "{ 'name':'protocol-server-api-key', 'unique': false, 'encrypted' : true, 'valueType':'string', 'description':'protocol-lorawan-chirp-v4-api-apikey', 'enDescription': 'Chirpstack Api Key, stored encrypted'}" + "," +
                  "{ 'name':'protocol-auto-create', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-lorawan-chirp-v4-auto-create', 'enDescription': 'True when unknown device are created automatically'}" + "," +
                  "{ 'name':'protocol-auto-create-group', 'unique': false, 'encrypted' : false, 'valueType':'groupid', 'description':'protocol-lorawan-chirp-v4-auto-create-group', 'enDescription': 'Group Id when the auto-create is true'}" +
                "]," +
                "'protocolIds':[ " +
                    "{ 'name':'lorawan-dynamic-ids', 'description':'protocol-lorawan-dynamic-ids', 'enDescription': 'LoRa Network Server provided device identifiers', 'mandatoryFields':[ " +
                    "] }," +
                    "{ 'name':'lorawan-static-ids', 'description':'protocol-lorawan-static-ids', 'enDescription': 'LoRaWAN OTAA static Ids', 'mandatoryFields':[ " +
                        "{ 'name':'lorawan-dev', 'unique': true, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-lorawan-id-deveui', 'enDescription': 'Device EUI64'}" + "," +
                        "{ 'name':'lorawan-join', 'unique': false, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-lorawan-id-joineui', 'enDescription': 'Join EUI, 128 bits hex format'}" + "," +
                        "{ 'name':'lorawan-key', 'unique': false, 'encrypted' : true, 'valueType':'string,^[0123456789ABCDEFabcdef]{32}$', 'description':'protocol-lorawan-id-appkey', 'enDescription': 'App Key, 128 bits hex format, stored encrypted'} " +
                    "] }" +
                " ]" +
        "}",
        "{'id':'system-sigfox-v2', 'version':1, " +
                "'protocolFamily':'protocol-sigfox', 'protocolType':'protocol-sigfox', 'protocolVersion':'protocol-version-sigfox-v2', 'description':'protocol-sigfox-v2','enDescription':'Sigfox V2', " +
                "'processingClassName':'com.disk91.capture.drivers.standard.SigfoxV2Driver', 'creationBy':'system', 'creationMs':0, 'defaultWideOpen':false, " +
                "'mandatoryFields':[ " +
                   "{ 'name':'protocol-sigfox-api-endpoint', 'unique': false, 'encrypted' : false, 'valueType':'string,^https?://', 'description':'protocol-sigfox-api-endpoint-desc', 'enDescription': 'Sigfox API Endpoint'}" + "," +
                   "{ 'name':'protocol-sigfox-api-user', 'unique': false, 'encrypted' : false, 'valueType':'string', 'description':'protocol-sigfox-api-user-desc', 'enDescription': 'Sigfox API User'}" + "," +
                   "{ 'name':'protocol-sigfox-api-password', 'unique': false, 'encrypted' : true, 'valueType':'string', 'description':'protocol-sigfox-api-password-desc', 'enDescription': 'Sigfox API Password, stored encrypted'}" +  "," +
                   "{ 'name':'protocol-sigfox-create-callback', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-sigfox-create-callback-desc', 'enDescription': 'Create the callback when true'}" + "," +
                   "{ 'name':'protocol-sigfox-device-type', 'unique': false, 'encrypted' : false, 'valueType':'string', 'description':'protocol-sigfox-device-type-desc', 'enDescription': 'Device Type name or Id for devices'}" + "," +
                   "{ 'name':'protocol-sigfox-group', 'unique': false, 'encrypted' : false, 'valueType':'string', 'description':'protocol-sigfox-group-desc', 'enDescription': 'Group name or Id for devices'}" + "," +
                   "{ 'name':'protocol-sigfox-id-reassignment', 'unique': false, 'encrypted' : false, 'valueType':'enum[no-reuse|reuse-last|reuse-first]', 'description':'protocol-sigfox-id-reassignment-desc', 'enDescription': 'ID reassignment strategy'}" +  "," +
                   "{ 'name':'protocol-sigfox-renewal', 'unique': false, 'encrypted' : false, 'valueType':'enum[true|default-false|force-false]', 'description':'protocol-sigfox-allow-renewal', 'enDescription': 'Register new device with subscription renewal set when true, default-false will manage renewal flag manually, force-false prohibit renewal'}" +  "," +
                   "{ 'name':'protocol-sigfox-subscription-enable', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-sigfox-subscription-enable-desc', 'enDescription': 'New subscription / renewal authorized'}" + "," +
                   "{ 'name':'protocol-sigfox-subscriptions', 'unique': false, 'encrypted' : false, 'valueType':'number', 'description':'protocol-sigfox-subscription-desc', 'enDescription': 'Number of available subscriptions. -1 unlimited, -2 request backend'}" + "," +
                   "{ 'name':'protocol-sigfox-auto-create', 'unique': false, 'encrypted' : false, 'valueType':'boolean', 'description':'protocol-sigfox-auto-create-desc', 'enDescription': 'True when unknown device are created automatically'}" + "," +
                   "{ 'name':'protocol-sigfox-auto-create-group', 'unique': false, 'encrypted' : false, 'valueType':'groupid', 'description':'protocol-sigfox-auto-create-group-desc', 'enDescription': 'Group Id when the auto-create is true'}" +
                "]," +
                "'protocolIds':[ " +
                   "{ 'name':'sigfox-id-pac', 'description':'protocol-sigfox-idpac', 'enDescription': 'Sigfox ID & PAC Credentials', 'mandatoryFields':[ " +
                        "{ 'name':'sigfox-id', 'unique': true, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{1,8}$', 'description':'protocol-sigfox-id-id', 'enDescription': 'Sigfox ID, 32 bits hex format'}" + "," +
                        "{ 'name':'sigfox-pac', 'unique': false, 'encrypted' : true, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-sigfox-id-pac', 'enDescription': 'Sigfox PAC, 128 bits hex format, stored encrypted'}" +
                   "] }," +
                   "{ 'name':'sigfox-id-pac-psk', 'description':'protocol-sigfox-id-pac-psk', 'enDescription': 'Sigfox ID,PAC with PSK Credentials', 'mandatoryFields':[ " +
                        "{ 'name':'sigfox-id', 'unique': true, 'encrypted' : false, 'valueType':'string,^[0123456789ABCDEFabcdef]{1,8}$', 'description':'protocol-sigfox-id-id', 'enDescription': 'Sigfox ID, 32 bits hex format'}" + "," +
                        "{ 'name':'sigfox-pac', 'unique': false, 'encrypted' : true, 'valueType':'string,^[0123456789ABCDEFabcdef]{16}$', 'description':'protocol-sigfox-id-pac', 'enDescription': 'Sigfox PAC, 128 bits hex format, stored encrypted'}" + "," +
                        "{ 'name':'sigfox-psk', 'unique': false, 'encrypted' : true, 'valueType':'string,^[0123456789ABCDEFabcdef]{32}$', 'description':'protocol-sigfox-id-psk', 'enDescription': 'Sigfox PSK, 128 bits hex format, stored encrypted'}" +
                   "] }" +
                "]" +
            "}",
    };

    /**
     * Return the number of pfProtocols expected in the cache from the initialization list above
     * This methods is mostly for tests
     */
    public int __countPfProtocols() { return pfProtocols.length; }

    /**
     * Returns the number of Protocols in cache, also mostly used by tests.
     */
    public int __countProtocolsInCache() { return this.protocolsCache.size(); }

    @PostConstruct
    public void initProtocolCache() {
        log.debug("[capture] Protocols init");
        this.loadProtocols();
        if ( this.verifyDefaultProtocols() ) {
            // some modification have been made, better reloading.
            this.loadProtocols();
        }
    }

    /**
     * Search a Protocol in the Cache and return a clone of it to make sure it will not
     * be modified by the caller
     */
    public Protocols getProtocol(
        String id
    ) throws ITNotFoundException {
        Protocols r = protocolsCache.get(id);
        if ( r == null ) {
            log.warn("[capture] Protocol {} searched but not found", id);
            throw new ITNotFoundException("capture-protocol-not-found");
        }
        return r.clone();
    }

    /**
     * Return the list of protocols available, clone it to avoid modification by the caller
     * @return list of protocols
     */
    public List<Protocols> getProtocols() {
        ArrayList<Protocols> _proto = new ArrayList<>();
        for ( Protocols r : this.protocolsCache.values() ) {
            _proto.add(r.clone());
        }
        return _proto;
    }

    /**
     * Add one Protocol, internal API. When the protocol is created, it is added to the database and
     * added to the cache. We need to update the cache of the different instances and for this
     * we need to call the message bus entity.
     * It's not possible to add an already existing protocol, in this cas it returns ITTooManyException
     * the protocol can exist with ID but mainly because the protocol family/type/version tree.
     */
    public void addProtocol(
       Protocols protocol
    ) throws ITTooManyException, ITParseException {
        if ( protocol.getId() != null && protocolsCache.containsKey(protocol.getId()) ) {
            log.error("[capture] Protocol creation impossible: {} already exists", protocol.getId());
            throw new ITTooManyException("capture-protocol-already-exists");
        }
        for ( Protocols _p : protocolsCache.values() ) {
            if ( _p.getProtocolFamily().compareTo(protocol.getProtocolFamily()) == 0 &&
                 _p.getProtocolType().compareTo(protocol.getProtocolType()) == 0 &&
                 _p.getProtocolVersion().compareTo(protocol.getProtocolVersion()) == 0 ) {
                log.error("[capture] Protocol creation impossible: protocol family/type/version combination already exists");
                throw new ITTooManyException("capture-protocol-already-exists");
            }
        }

        if ( ! protocol.getProtocolFamily().matches("^[a-z\\-]*$") ) {
            log.error("[capture] Protocol family must be lowercase a-z and - only, was {}",protocol.getProtocolFamily());
            throw new ITParseException("protocol-family-invalid-format");
        }
        if ( ! protocol.getProtocolType().matches("^[a-z\\-]*$") ) {
            log.error("[capture] Protocol type must be lowercase a-z and - only, was {}",protocol.getProtocolType());
            throw new ITParseException("protocol-type-invalid-format");
        }
        if ( ! protocol.getProtocolVersion().matches("^[a-z\\-]*$") ) {
            log.error("[capture] Protocol version must be lowercase a-z and - only, was {}",protocol.getProtocolVersion());
            throw new ITParseException("protocol-version-invalid-format");
        }
        if ( ! protocol.getDescription().matches("^[a-z\\-]*$") ) {
            log.error("[capture] Protocol description must be lowercase a-z and - only, was {}",protocol.getDescription());
            throw new ITParseException("protocol-description-invalid-format");
        }

        // database will set the Id.
        if ( protocol.getId() != null ) protocol.setId(null);
        Protocols p = protocolsRepository.save(protocol);
        protocolsCache.put(p.getId(), p);

        // Broadcast other instances to flush their cache for this device
        IntegrationQuery iq = new IntegrationQuery(ModuleCatalog.Modules.CAPTURE, commonConfig.getInstanceId());
        iq.setServiceNameDest(ModuleCatalog.Modules.CAPTURE);
        iq.setType(IntegrationQuery.QueryType.TYPE_BROADCAST);
        iq.setAction(CAPTURE_ACTION_RELOAD_CACHE_PROTOCOL.ordinal());
        iq.setQuery(null);
        iq.setRoute(IntegrationQuery.getRoutefromRouteString(captureConfig.getCaptureIntracomMedium()));
        try {
            integrationService.processQuery(iq);
        } catch (ITOverQuotaException ignored) {}

    }



    /**
     * Load or reload the protocols from the database
     * This method is synchronized to avoid multiple reload at the same time
     */
    synchronized private void loadProtocols() {
        List<Protocols> all = protocolsRepository.findAll();
        protocolsCache.clear();
        // load the platform protocol from String structure
        ObjectMapper mapper = new ObjectMapper();
        mapper.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        for ( String r : pfProtocols ) {
            try {
                Protocols p = mapper.readValue(r.replace("'", "\""), Protocols.class);
                p.setCreationMs(Now.NowUtcMs());
                protocolsCache.putIfAbsent(p.getId(), p);
            } catch (JsonProcessingException e) {
                log.error("[capture] Error loading platform protocols {} due to {}", r, e.getMessage());
                log.error("[capture] Definition is {}", r.replace("'", "\""));
            }
        }
        // load the custom roles if any
        all.forEach((r) -> protocolsCache.putIfAbsent(r.getId(), r));
        log.info("[capture] {} Protocols (re)loaded", protocolsCache.size());
    }

    /**
     * Resync the protocol database with the static definition in pfProtocols
     * this is used when the static definition has changed, and we need to update it.
     * It uses the version for this.
     * The static protocols defined in pfProtocols are not persisting in the database so this is
     * normally not doing many things ... but the function is here for later update
     * structure and may be improved when necessary.
     * Return true if at least one role has been updated and the cache need to be reloaded
     */
    synchronized private boolean verifyDefaultProtocols() {

        boolean modified = false;
        List<Protocols> all = protocolsRepository.findAll();

        // load the platform role from String structure
        HashMap<String,Protocols> defaultProtocols = new HashMap<>();
        ObjectMapper mapper = new ObjectMapper();
        mapper.setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL);
        for ( String r : pfProtocols ) {
            try {
                Protocols p = mapper.readValue(r.replace("'", "\""), Protocols.class);
                p.setCreationMs(Now.NowUtcMs());
                defaultProtocols.put(p.getId(),p);
            } catch (JsonProcessingException e) {
                log.error("[capture] Error processing platform protocols {} due to {}", r, e.getMessage());
            }
        }

        // process the db comparison
        for (Protocols r : all ) {
            Protocols _r = defaultProtocols.get(r.getId());
            if ( _r != null ) {
                // role exists in default, check versions
                if (r.getVersion() < _r.getVersion()) {
                    // need to update the role
                    protocolsRepository.save(_r);
                    log.info("[capture] Protocol {} updated to version {}", r.getDescription(), r.getVersion());
                    modified = true;
                }
            }
        }
        return modified;
    }


}

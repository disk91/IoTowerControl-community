/*
 * Copyright (c) - Paul Pinault (aka disk91) - 2026.
 *
 *    This software component is proprietary and may not be used without prior agreement
 *    and obtaining a license provided by its author. This software must not be
 *    redistributed in source code form that could be converted to a free/open-source license.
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

package com.disk91.contacts.mdb.repositories;

import com.disk91.contacts.mdb.entities.PrivContact;
import com.disk91.users.mdb.entities.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PrivContactRepository extends MongoRepository<PrivContact,String> {

    public List<PrivContact> findPrivContactsByOwnerLogin(String ownerLogin);

    /**
     * Paginated version for the list endpoint, sorted by the Pageable sort directive.
     * @param ownerLogin - login hash of the owner
     * @param pageable - pagination and sort parameters
     * @return page of contacts
     */
    public Page<PrivContact> findPrivContactsByOwnerLogin(String ownerLogin, Pageable pageable);

    /**
     * Find all contacts belonging to any of the given groups.
     * Used by the alert fan-out when an alert targets multiple groups.
     * @param groupShortIds - list of group shortIds to search for
     * @return deduplicated list of contacts belonging to at least one of the groups
     */
    @Query("{ 'groups': { $in: ?0 } }")
    public List<PrivContact> findByGroupsMembership(List<String> groupShortIds);

    /**
     * Paginated version of findByGroupsMembership.
     * @param groupShortIds - list of group shortIds to search for
     * @param pageable - pagination and sort parameters
     * @return page of contacts belonging to at least one of the groups
     */
    @Query("{ 'groups': { $in: ?0 } }")
    public Page<PrivContact> findByGroupsMembership(List<String> groupShortIds, Pageable pageable);


    /**
     * Returns the list of contacts that belong to the user and have a phone number matching the one provided.
     * @param ownerLogin - login hash of the owner
     * @param phoneHash - hash of the phone number
     * @return list of contacts matching the criteria
     */
    public List<PrivContact> findByOwnerLoginAndPhoneHash(String ownerLogin, String phoneHash);

    /**
     * Returns the list of contacts for which the custom field contains the specified key and value.
     * This only works with custom fields that store plaintext values, unless the value has been re-encrypted before being sent.
     *
     * @param customFieldName
     * @param customFieldValue
     * @return
     */
    @Query("{ 'customFields': { $elemMatch: { 'name': ?0, 'value': ?1 } } }")
    public List<PrivContact> findPrivContactsByCustomFieldNameAndValue(String customFieldName, String customFieldValue);


}

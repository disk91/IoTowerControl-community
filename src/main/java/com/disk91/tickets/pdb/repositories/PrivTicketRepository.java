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
package com.disk91.tickets.pdb.repositories;

import com.disk91.tickets.pdb.entities.PrivTicket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PrivTicketRepository extends CrudRepository<PrivTicket, Long> {

       /**
        * Find all private tickets for a given user login and matching any of the provided statuses.
        * @param userLogin - the login of the user owning the tickets
        * @param statuses - list of statuses to filter (IN clause)
        * @return list of matching PrivTicket
        */
       List<PrivTicket> findByUserLoginAndStatusInOrderByIdDesc(String userLogin, List<String> statuses);

       /**
        * Find paginated private tickets for a given user login and matching any of the provided statuses, sorted by id desc.
        * @param statuses - list of statuses to filter (IN clause)
        * @param pageable - pagination and sorting parameters
        * @return page of matching PrivTicket
        */
       Page<PrivTicket> findByStatusIn(List<String> statuses, Pageable pageable);
       int countByStatusIn(@Param("statuses") List<String> statuses);

       /**
        * Find paginated private tickets where topic contains the keyword (case insensitive) and status matches any of the provided statuses.
        * @param keyword - keyword to search in topic (case insensitive)
        * @param statuses - list of statuses to filter (IN clause)
        * @return page of matching PrivTicket
        */
       List<PrivTicket> findByTopicContainingIgnoreCaseAndStatusIn(String keyword, List<String> statuses);
       int countByTopicContainingIgnoreCaseAndStatusIn(String keyword, List<String> statuses);


       /**
        * Count the number of ticket crated by one user, open, with user_pending status true
        * Normal user knows actions he has on ticket
        *
        * @param userLogin
        * @param statuses
        * @param userPending
        * @return
        */
       int countByUserLoginAndStatusInAndUserPending(String userLogin, List<String> statuses, boolean userPending);

       /**
        * Count the tickets open with ending action from support manager
        * @param statuses
        * @param adminPending
        * @return
        */
       int countByStatusInAndAdminPending(List<String> statuses, boolean adminPending);


       /**
        * Count the tickets specifically assigned to a support manager currently open
        *
        * @param assignedTo
        * @param statuses
        * @return
        */
       int countByAssignedToAndStatusIn(String assignedTo, List<String> statuses);


       // --- KB & FAQ specific queries ---
       // @TODO : manage paging for high number of tickets in KB/FAQ

       /**
        * Get the tickets eligible for public FAQ
        */
        List<PrivTicket> findByFaqPublicTrueAndStatusIn(List<String> statuses);

       List<PrivTicket> findByFaqPublicTrueAndStatusInOrderByIdDesc(List<String> statuses);

       /**
        * Get the tickets eligible for non public FAQ
        */
       List<PrivTicket> findByFaqEligibleTrueAndStatusIn(List<String> statuses);

       List<PrivTicket> findByFaqEligibleTrueAndStatusInOrderByIdDesc(List<String> statuses);

       /**
        * Get the tickets eligible or KB
        */
       List<PrivTicket> findByStatusIn(List<String> statuses);

}

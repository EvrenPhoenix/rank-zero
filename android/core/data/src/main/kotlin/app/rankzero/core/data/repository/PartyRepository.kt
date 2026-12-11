package app.rankzero.core.data.repository

import app.rankzero.core.data.network.JoinPartyRequest
import app.rankzero.core.data.network.MatchResultDto
import app.rankzero.core.data.network.PartyDto
import app.rankzero.core.data.network.PartyResponse
import app.rankzero.core.data.network.RankZeroApi
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Party actions (ADR-0014). Online only: a party is other people, so there is nothing
 * useful to do offline. Training itself never waits on this (ADR-0012).
 */
@Singleton
class PartyRepository @Inject constructor(private val api: RankZeroApi) {
    suspend fun party(): Result<PartyDto?> = runCatchingIo { api.party().party }
    /** Your party, or whether you're waiting for a match. */
    suspend fun state(): Result<PartyResponse> = runCatchingIo { api.party() }
    suspend fun findMatch(): Result<MatchResultDto> = runCatchingIo { api.findMatch() }
    suspend fun stopMatch(): Result<Unit> = runCatchingIo { api.stopMatch() }
    suspend fun create(): Result<PartyDto?> = runCatchingIo { api.createParty().party }
    suspend fun join(code: String): Result<PartyDto?> = runCatchingIo { api.joinParty(JoinPartyRequest(code.trim())).party }
    suspend fun leave(): Result<Unit> = runCatchingIo { api.leaveParty() }
    suspend fun renewInvite(): Result<PartyDto?> = runCatchingIo { api.renewInvite().party }
    suspend fun remove(userId: String): Result<PartyDto?> = runCatchingIo { api.removeMember(userId).party }
}

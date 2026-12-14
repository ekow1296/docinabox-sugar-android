// DocInABox Sugar: stand-in for Juggluco's internet mirroring (Common/src/main/cpp/net/ICE/: ICE.cpp,
// ICE_data.cpp, ContextHTTPS.cpp, and libjuice), which is not compiled into Sugar (CMakeLists.txt,
// DOCINABOX). It connected the patient's devices over the internet through a signalling server, a
// STUN server (stun.l.google.com) and TURN relays (Twilio, ExpressTurn or one the patient set), so
// readings could pass through third parties. Mirroring over the patient's own Wi-Fi stays.
//
// Juggluco's mirroring code still names these (ICEConnect.hpp, ICEstatus.cpp, backupjava.cpp,
// datbackup.cpp), but no internet connection is ever made: ICEConnect::newConnection refuses it under
// DOCINABOX, the controls are hidden, and nothing here connects, sends or receives.
#include "net/ICE/ICEConnect.hpp"
#include "libjuice/include/juice/juggluco.h"

int hostselect(std::string_view) { return 0; }
void recreateAgents() {}
void startReceiverThread(int) {}
void ICEConnect::clearCandidates() {}
void ICEConnect::handleCandidates() {}

int ICE_data::receive(juice_agent_t *, char *, const int) { return -1; }
int ICE_data::senddata(juice_agent_t *, const char *, int) { return -1; }
void ICE_data::shutDown(juice_agent_t *) {}
void ICE_data::end(juice_agent_t *) {}
void ICE_data::setshutdown() {}

extern "C" {
void juice_destroy(juice_agent_t *) {}
juice_state_t juice_get_state(juice_agent_t *) { return JUICE_STATE_FAILED; }
const char *juice_state_to_string(juice_state_t) { return "failed"; }
void juice_set_log_level(juice_log_level_t) {}
int juice_get_selected_addresses_inc_type(juice_agent_t *, char *, size_t, char *, size_t) { return JUICE_ERR_FAILED; }
}

// Defined in ContextHTTPS.cpp (not compiled into Sugar); the on-phone HTTPS web server
// (watchserver/sslserver.cpp) sets it when it loads OpenSSL.
struct ssl_st;
int (*SSL_get_errorptr)(const ssl_st *ssl, int ret) = nullptr;

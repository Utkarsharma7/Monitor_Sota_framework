#include "ring_buffer.h"
#include "sump_agent.h"

// Template instantiation for MetricSample
template class sump::SpscRingBuffer<sump::agent::MetricSample>;
